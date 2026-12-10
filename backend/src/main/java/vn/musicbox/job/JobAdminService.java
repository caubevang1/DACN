package vn.musicbox.job;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.shared.exception.ApiException;

/** Job admin: list failures, retry, trigger geocoding and duplicate scans. */
@Service
public class JobAdminService {

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final JobQueue queue;
    private final AuditService audit;
    private final Clock clock;

    public JobAdminService(JdbcClient jdbc, JsonMapper json, JobQueue queue, AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.queue = queue;
        this.audit = audit;
        this.clock = clock;
    }

    public record JobView(long id, String type, JsonNode payload, String status, int attempts, OffsetDateTime runAt,
            OffsetDateTime lockedUntil, String lastError, OffsetDateTime createdAt, String venueName) {
    }

    /** {@code doneLast24h}: jobs finished in the last 24 hours. */
    public record JobCounts(long pending, long running, long failed, long done, long doneLast24h) {
    }

    public record JobPage(List<JobView> items, JobCounts counts) {
    }

    @Transactional(readOnly = true)
    public JobPage list(String status, int limit) {
        List<JobView> items = jdbc.sql("""
                SELECT j.id, j.type, j.payload::text AS payload, j.status, j.attempts, j.run_at, j.locked_until,
                       j.last_error, j.created_at, v.name AS venue_name
                FROM jobs j
                LEFT JOIN sources s ON s.id = CASE WHEN jsonb_exists(j.payload, 'sourceId') THEN (j.payload ->> 'sourceId')::bigint END
                LEFT JOIN venue_pages vp ON vp.id = CASE WHEN jsonb_exists(j.payload, 'venuePageId')
                        THEN (j.payload ->> 'venuePageId')::bigint END
                LEFT JOIN venues v ON v.id = coalesce(s.venue_id, vp.venue_id,
                        CASE WHEN jsonb_exists(j.payload, 'venueId') THEN (j.payload ->> 'venueId')::bigint END)
                WHERE (CAST(:status AS text) IS NULL OR j.status = :status
                       OR (:status = 'OPEN' AND j.status IN ('PENDING', 'RUNNING')))
                ORDER BY j.id DESC
                LIMIT :limit
                """)
                .param("status", status)
                .param("limit", limit)
                .query((rs, i) -> new JobView(rs.getLong("id"), rs.getString("type"),
                        json.readTree(rs.getString("payload")), rs.getString("status"), rs.getInt("attempts"),
                        rs.getObject("run_at", OffsetDateTime.class), rs.getObject("locked_until", OffsetDateTime.class),
                        rs.getString("last_error"), rs.getObject("created_at", OffsetDateTime.class),
                        rs.getString("venue_name")))
                .list();
        Map<String, Long> counts = jdbc.sql("SELECT status, count(*) AS n FROM jobs GROUP BY status")
                .query((rs, i) -> Map.entry(rs.getString("status"), rs.getLong("n")))
                .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        long recent = jdbc.sql("SELECT count(*) FROM jobs WHERE status = 'DONE' AND finished_at >= ?")
                .param(OffsetDateTime.now(clock).minusHours(24))
                .query(Long.class).single();
        return new JobPage(items, new JobCounts(counts.getOrDefault("PENDING", 0L), counts.getOrDefault("RUNNING", 0L),
                counts.getOrDefault("FAILED", 0L), counts.getOrDefault("DONE", 0L), recent));
    }

    /** Retries a FAILED job: back to PENDING with attempts reset, and wakes the worker. */
    @Transactional
    public void retry(long actorId, long id) {
        String type = jdbc.sql("""
                UPDATE jobs SET status = 'PENDING', attempts = 0, run_at = :now, locked_until = NULL
                WHERE id = :id AND status = 'FAILED'
                RETURNING type
                """)
                .param("now", OffsetDateTime.now(clock))
                .param("id", id)
                .query(String.class)
                .optional()
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "JOB_NOT_FAILED",
                        "Chỉ chạy lại được tác vụ đang ở trạng thái lỗi"));
        jdbc.sql("SELECT pg_notify('jobs', ?)").param(type).query(String.class).optional();
        audit.record(actorId, "JOB_RETRIED", "job", id, null, Map.of("type", type));
    }

    public record RetriedJobs(int retried) {
    }

    /** Retries every FAILED job at once. */
    @Transactional
    public RetriedJobs retryAllFailed(long actorId) {
        List<String> types = jdbc.sql("""
                UPDATE jobs SET status = 'PENDING', attempts = 0, run_at = :now, locked_until = NULL
                WHERE status = 'FAILED'
                RETURNING type
                """)
                .param("now", OffsetDateTime.now(clock))
                .query(String.class)
                .list();
        for (String type : new TreeSet<>(types)) {
            jdbc.sql("SELECT pg_notify('jobs', ?)").param(type).query(String.class).optional();
        }
        audit.record(actorId, "JOBS_RETRIED", "job", null, null, Map.of("count", types.size()));
        return new RetriedJobs(types.size());
    }

    /** Normalizes the address and geocodes one venue. */
    @Transactional
    public long geocodeVenue(long actorId, long venueId) {
        Boolean exists = jdbc.sql("SELECT status <> 'MERGED' FROM venues WHERE id = ?").param(venueId)
                .query(Boolean.class).optional()
                .orElseThrow(() -> ApiException.notFound("VENUE_NOT_FOUND", "Không tìm thấy quán"));
        if (!exists) {
            throw ApiException.conflict("VENUE_MERGED", "Quán đã được gộp vào quán khác");
        }
        if (queue.hasOpen(JobTypes.GEOCODE_VENUE, "venueId", venueId)) {
            throw ApiException.conflict("JOB_ALREADY_QUEUED", "Quán này đang chờ chuẩn hóa địa chỉ");
        }
        long jobId = queue.enqueue(JobTypes.GEOCODE_VENUE, Map.of("venueId", venueId), null).orElseThrow();
        audit.record(actorId, "JOB_CREATED", "job", jobId, null, Map.of("type", JobTypes.GEOCODE_VENUE, "venueId", venueId));
        return jobId;
    }

    public record GeocodeQueued(int queued, int venues) {
    }

    /**
     * Geocodes every venue without coordinates that has an address. Skips merged venues, venues whose geocoding is
     * already queued and venues with an address proposal still waiting for review.
     */
    @Transactional
    public GeocodeQueued geocodeMissing(long actorId) {
        List<Long> venues = jdbc.sql("""
                SELECT v.id FROM venues v
                WHERE v.location IS NULL AND v.status <> 'MERGED'
                  AND coalesce(nullif(btrim(v.address_raw), ''), nullif(btrim(v.address_norm), '')) IS NOT NULL
                  AND NOT EXISTS (SELECT 1 FROM proposals p
                                  WHERE p.venue_id = v.id AND p.target_type = 'ADDRESS'
                                    AND p.status IN ('PENDING', 'AWAITING_OWNER'))
                ORDER BY v.id
                """).query(Long.class).list();
        int queued = 0;
        for (long venueId : venues) {
            if (!queue.hasOpen(JobTypes.GEOCODE_VENUE, "venueId", venueId)
                    && queue.enqueue(JobTypes.GEOCODE_VENUE, Map.of("venueId", venueId), null).isPresent()) {
                queued++;
            }
        }
        audit.record(actorId, "JOBS_CREATED", "job", null, null,
                Map.of("type", JobTypes.GEOCODE_VENUE, "queued", queued, "venues", venues.size()));
        return new GeocodeQueued(queued, venues.size());
    }

    /** Scans all venues for duplicate pairs. */
    @Transactional
    public long scanDuplicates(long actorId) {
        if (queue.hasOpen(JobTypes.SCAN_DUPLICATES, null, null)) {
            throw ApiException.conflict("JOB_ALREADY_QUEUED", "Đang có một lượt quét quán trùng chưa xong");
        }
        long jobId = queue.enqueue(JobTypes.SCAN_DUPLICATES, Map.of(), null).orElseThrow();
        audit.record(actorId, "JOB_CREATED", "job", jobId, null, Map.of("type", JobTypes.SCAN_DUPLICATES));
        return jobId;
    }
}
