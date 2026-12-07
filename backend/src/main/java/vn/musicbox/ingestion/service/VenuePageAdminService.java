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

/** Admin view of the fanpages collected by the worker, and "collect now". */
@Service
public class VenuePageAdminService {

    /** Latest crawl run of a page; status null = never run. */
    public record VenuePageRow(long id, long venueId, String venueName, String venueSlug, String venueStatus,
            String pageUrl, boolean connected, OffsetDateTime lastPostAt, long posts30d, Long lastJobId,
            String lastJobStatus, String lastJobError, OffsetDateTime lastJobAt) {
    }

    public record CrawlQueued(long jobId) {
    }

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
                       (SELECT count(*) FROM sources s
                        WHERE s.venue_id = vp.venue_id AND s.channel = 'APIFY'
                          AND s.collected_at >= :since) AS posts30d,
                       j.id AS job_id, j.status AS job_status, j.last_error, j.created_at AS job_at
                FROM venue_pages vp
                JOIN venues v ON v.id = vp.venue_id
                LEFT JOIN LATERAL (
                    SELECT id, status, last_error, created_at FROM jobs
                    WHERE type = 'crawl' AND payload ->> 'venuePageId' = vp.id::text
                    ORDER BY created_at DESC, id DESC LIMIT 1) j ON true
                ORDER BY v.status = 'ACTIVE' DESC, v.name
                """)
                .param("since", OffsetDateTime.now(clock).minusDays(30))
                .query((rs, i) -> new VenuePageRow(rs.getLong("id"), rs.getLong("venue_id"), rs.getString("name"),
                        rs.getString("slug"), rs.getString("status"), rs.getString("page_url"),
                        rs.getBoolean("connected"), rs.getObject("last_post_at", OffsetDateTime.class),
                        rs.getLong("posts30d"), rs.getObject("job_id", Long.class), rs.getString("job_status"),
                        rs.getString("last_error"), rs.getObject("job_at", OffsetDateTime.class)))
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
        String minute = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC)
                .truncatedTo(ChronoUnit.MINUTES).toString();
        long jobId = jobs.enqueue(JobTypes.CRAWL, Map.of("venuePageId", pageId),
                "crawl:manual:" + pageId + ":" + minute)
                .orElseThrow(() -> ApiException.conflict("CRAWL_ALREADY_QUEUED",
                        "Vừa yêu cầu thu thập trang này, vui lòng đợi một phút"));
        audit.record(actorId, "CRAWL_REQUESTED", "venue_page", pageId, null, Map.of("jobId", jobId));
        return new CrawlQueued(jobId);
    }
}
