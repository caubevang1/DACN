package vn.musicbox.ingestion.service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobTypes;
import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.venue.dto.VenueDtos.AvatarView;
import vn.musicbox.venue.repository.VenueAvatarRepository;

/** Admin view of the fanpages collected by the worker, and "collect now". */
@Service
public class VenuePageAdminService {

    /** Latest crawl run of a page; status null = never run. {@code latestPostText}: start of the newest post. */
    public record VenuePageRow(long id, long venueId, String venueName, String venueSlug, String venueStatus,
            String pageUrl, boolean connected, OffsetDateTime lastPostAt, String latestPostText, long posts30d,
            Long lastJobId, String lastJobStatus, String lastJobError, OffsetDateTime lastJobAt,
            /** Avatar shown for the venue (uploaded or fanpage picture); null = none yet */
            String avatarUrl) {
    }

    public record CrawlQueued(long jobId) {
    }

    /** {@code queued} of {@code pages} eligible pages (the rest were already queued this minute). */
    public record CrawlAllQueued(int queued, int pages) {
    }

    private static final int PREVIEW_CHARS = 160;

    private final JdbcClient jdbc;
    private final JobQueue jobs;
    private final AuditService audit;
    private final Clock clock;

    public VenuePageAdminService(JdbcClient jdbc, JobQueue jobs, AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.jobs = jobs;
        this.audit = audit;
        this.clock = clock;
    }

    public List<VenuePageRow> list() {
        return jdbc.sql("""
                SELECT vp.id, vp.venue_id, v.name, v.slug, v.status, vp.page_url, vp.connected, vp.last_post_at,
                       (SELECT left(s.content_text, :preview) FROM sources s
                        WHERE s.venue_id = vp.venue_id AND s.channel = 'APIFY'
                        ORDER BY s.posted_at DESC NULLS LAST, s.id DESC LIMIT 1) AS latest_text,
                       (SELECT count(*) FROM sources s
                        WHERE s.venue_id = vp.venue_id AND s.channel = 'APIFY'
                          AND s.collected_at >= :since) AS posts30d,
                       j.id AS job_id, j.status AS job_status, j.last_error, j.created_at AS job_at,
                       %s AS avatar_key
                FROM venue_pages vp
                JOIN venues v ON v.id = vp.venue_id
                LEFT JOIN LATERAL (
                    SELECT id, status, last_error, created_at FROM jobs
                    WHERE type = 'crawl' AND payload ->> 'venuePageId' = vp.id::text
                    ORDER BY created_at DESC, id DESC LIMIT 1) j ON true
                ORDER BY v.status = 'ACTIVE' DESC, v.name
                """.formatted(VenueAvatarRepository.SHOWN_KEY))
                .param("since", OffsetDateTime.now(clock).minusDays(30))
                .param("preview", PREVIEW_CHARS)
                .query((rs, i) -> new VenuePageRow(rs.getLong("id"), rs.getLong("venue_id"), rs.getString("name"),
                        rs.getString("slug"), rs.getString("status"), rs.getString("page_url"),
                        rs.getBoolean("connected"), rs.getObject("last_post_at", OffsetDateTime.class),
                        rs.getString("latest_text"), rs.getLong("posts30d"), rs.getObject("job_id", Long.class), rs.getString("job_status"),
                        rs.getString("last_error"), rs.getObject("job_at", OffsetDateTime.class),
                        AvatarView.urlOf(rs.getLong("venue_id"), rs.getString("avatar_key"))))
                .list();
    }

    /** Queues a crawl now; one manual run per page and minute. */
    @Transactional
    public CrawlQueued crawlNow(long actorId, long pageId) {
        String status = jdbc.sql("""
                SELECT v.status FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id WHERE vp.id = ?
                """).param(pageId).query(String.class).optional()
                .orElseThrow(() -> ApiException.notFound("PAGE_NOT_FOUND", "Không tìm thấy fanpage"));
        if (!"ACTIVE".equals(status)) {
            throw ApiException.conflict("VENUE_NOT_ACTIVE", "Quán không còn hiển thị, không thu thập fanpage");
        }
        long jobId = jobs.enqueue(JobTypes.CRAWL, Map.of("venuePageId", pageId), manualKey(pageId))
                .orElseThrow(() -> ApiException.conflict("CRAWL_ALREADY_QUEUED",
                        "Vừa yêu cầu thu thập trang này, vui lòng đợi một phút"));
        audit.record(actorId, "CRAWL_REQUESTED", "venue_page", pageId, null, Map.of("jobId", jobId));
        return new CrawlQueued(jobId);
    }

    /** Queues a crawl for every page the scheduler would crawl (active venue, not connected through the Graph API). */
    @Transactional
    public CrawlAllQueued crawlAll(long actorId) {
        List<Long> pages = jdbc.sql("""
                SELECT vp.id FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE v.status = 'ACTIVE' AND NOT vp.connected
                ORDER BY vp.id
                """).query(Long.class).list();
        int queued = 0;
        for (long pageId : pages) {
            if (jobs.enqueue(JobTypes.CRAWL, Map.of("venuePageId", pageId), manualKey(pageId)).isPresent()) {
                queued++;
            }
        }
        audit.record(actorId, "CRAWL_ALL_REQUESTED", "venue_page", null, null,
                Map.of("queued", queued, "pages", pages.size()));
        return new CrawlAllQueued(queued, pages.size());
    }

    /**
     * Fetches the profile picture of every page of an active venue now, also pages that already have one.
     * Venues with an uploaded picture are skipped: the fanpage picture would not show.
     */
    @Transactional
    public CrawlAllQueued fetchAvatars(long actorId) {
        List<Long> pages = jdbc.sql("""
                SELECT vp.id FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE v.status = 'ACTIVE' AND v.avatar_key IS NULL
                ORDER BY vp.id
                """).query(Long.class).list();
        int queued = 0;
        for (long pageId : pages) {
            if (jobs.enqueue(JobTypes.PAGE_AVATAR, Map.of("venuePageId", pageId), manualKey("page_avatar", pageId))
                    .isPresent()) {
                queued++;
            }
        }
        audit.record(actorId, "PAGE_AVATARS_REQUESTED", "venue_page", null, null,
                Map.of("queued", queued, "pages", pages.size()));
        return new CrawlAllQueued(queued, pages.size());
    }

    /** Fetches one page's profile picture now. */
    @Transactional
    public void fetchAvatar(long actorId, long pageId) {
        record Page(String status, boolean uploaded) {
        }
        Page page = jdbc.sql("""
                SELECT v.status, v.avatar_key IS NOT NULL AS uploaded
                FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id WHERE vp.id = ?
                """).param(pageId).query((rs, i) -> new Page(rs.getString("status"), rs.getBoolean("uploaded")))
                .optional()
                .orElseThrow(() -> ApiException.notFound("PAGE_NOT_FOUND", "Không tìm thấy fanpage"));
        if (!"ACTIVE".equals(page.status())) {
            throw ApiException.conflict("VENUE_NOT_ACTIVE", "Quán không còn hiển thị, không lấy ảnh fanpage");
        }
        if (page.uploaded()) {
            throw ApiException.conflict("AVATAR_UPLOADED", "Quán đã có ảnh tải lên, ảnh fanpage sẽ không hiện");
        }
        jobs.enqueue(JobTypes.PAGE_AVATAR, Map.of("venuePageId", pageId), manualKey("page_avatar", pageId))
                .orElseThrow(() -> ApiException.conflict("AVATAR_ALREADY_QUEUED", "Vừa xếp lấy ảnh cho fanpage này, thử lại sau 1 phút"));
        audit.record(actorId, "PAGE_AVATARS_REQUESTED", "venue_page", pageId, null, Map.of("queued", 1, "pages", 1));
    }

    private String manualKey(long pageId) {
        return manualKey("crawl", pageId);
    }

    /** One manual run per job type, page and minute. */
    private String manualKey(String type, long pageId) {
        String minute = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC)
                .truncatedTo(ChronoUnit.MINUTES).toString();
        return type + ":manual:" + pageId + ":" + minute;
    }
}
