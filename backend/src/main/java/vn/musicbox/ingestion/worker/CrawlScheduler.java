package vn.musicbox.ingestion.worker;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.musicbox.ingestion.apify.ApifyClient;
import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobTypes;

/**
 * Twice a day queues one crawl job per fanpage of an active venue (pages connected through the Graph API
 * are left to that channel). The dedup key per venue, day and round keeps several workers from doubling runs.
 * Also queues the fanpage profile pictures that are due (see {@link #queueAvatars}).
 * Triggered by RecurringJobs (cron musicbox.crawl.cron).
 */
@Component
@Profile("worker")
public class CrawlScheduler {

    /** A fanpage picture is fetched again after this many days. */
    static final int AVATAR_REFRESH_DAYS = 30;

    private static final Logger log = LoggerFactory.getLogger(CrawlScheduler.class);

    private final JdbcClient jdbc;
    private final JobQueue jobs;
    private final ApifyClient apify;
    private final Clock clock;
    private final AtomicBoolean warned = new AtomicBoolean();

    public CrawlScheduler(JdbcClient jdbc, JobQueue jobs, ApifyClient apify, Clock clock) {
        this.jdbc = jdbc;
        this.jobs = jobs;
        this.apify = apify;
        this.clock = clock;
    }

    /** Number of jobs queued (0 without a token). */
    public int queueAll(LocalDateTime now) {
        if (!apify.configured()) {
            if (warned.compareAndSet(false, true)) {
                log.info("Fanpage crawl off: APIFY_TOKEN not set");
            }
            return 0;
        }
        String round = now.getHour() < 12 ? "am" : "pm";
        record Row(long pageId, long venueId) {
        }
        List<Row> pages = jdbc.sql("""
                SELECT vp.id, vp.venue_id FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE v.status = 'ACTIVE' AND NOT vp.connected
                ORDER BY vp.id
                """)
                .query((rs, i) -> new Row(rs.getLong(1), rs.getLong(2)))
                .list();
        int queued = 0;
        for (Row p : pages) {
            String key = "crawl:%d:%s:%s".formatted(p.venueId(), now.toLocalDate(), round);
            if (jobs.enqueue(JobTypes.CRAWL, Map.of("venuePageId", p.pageId()), key).isPresent()) {
                queued++;
            }
        }
        log.info("Queued {} fanpage crawls ({} pages)", queued, pages.size());
        queueAvatars(now);
        return queued;
    }

    /**
     * Profile pictures of pages never checked or checked more than 30 days ago, skipping venues with an
     * uploaded avatar. At most one job per page and month, so a page that keeps failing costs one run a month.
     */
    int queueAvatars(LocalDateTime now) {
        List<Long> pages = jdbc.sql("""
                SELECT vp.id FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE v.status = 'ACTIVE' AND v.avatar_key IS NULL
                  AND (vp.avatar_checked_at IS NULL OR vp.avatar_checked_at < ?)
                ORDER BY vp.id
                """)
                .param(now.minusDays(AVATAR_REFRESH_DAYS).atZone(clock.getZone()).toOffsetDateTime())
                .query(Long.class)
                .list();
        String month = "%d-%02d".formatted(now.getYear(), now.getMonthValue());
        int queued = 0;
        for (long pageId : pages) {
            if (jobs.enqueue(JobTypes.PAGE_AVATAR, Map.of("venuePageId", pageId),
                    "page_avatar:%d:%s".formatted(pageId, month)).isPresent()) {
                queued++;
            }
        }
        if (queued > 0) {
            log.info("Queued {} fanpage avatars", queued);
        }
        return queued;
    }
}
