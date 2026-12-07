package vn.musicbox.ingestion.worker;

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
 * Triggered by RecurringJobs (cron musicbox.crawl.cron).
 */
@Component
@Profile("worker")
public class CrawlScheduler {

    private static final Logger log = LoggerFactory.getLogger(CrawlScheduler.class);

    private final JdbcClient jdbc;
    private final JobQueue jobs;
    private final ApifyClient apify;
    private final AtomicBoolean warned = new AtomicBoolean();

    public CrawlScheduler(JdbcClient jdbc, JobQueue jobs, ApifyClient apify) {
        this.jdbc = jdbc;
        this.jobs = jobs;
        this.apify = apify;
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
        return queued;
    }
}
