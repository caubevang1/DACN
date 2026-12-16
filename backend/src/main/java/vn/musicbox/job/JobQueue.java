package vn.musicbox.job;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * Job queue on the {@code jobs} table.
 * <ul>
 * <li>Claims with UPDATE ... FOR UPDATE SKIP LOCKED, so parallel workers never take the same job.</li>
 * <li>RUNNING jobs past {@code locked_until} (crashed worker) are claimed again.</li>
 * <li>Transient errors retry after 1, 5 and 30 minutes, then FAILED.</li>
 * </ul>
 * Time comes from the app {@link Clock}, not the database now(), so tests can control it.
 */
@Component
public class JobQueue {

    /** Lease length; a job not finished by then is considered abandoned. */
    public static final Duration LOCK = Duration.ofMinutes(5);
    /** Delay before retry 1, 2 and 3. */
    public static final List<Duration> RETRY_DELAYS = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5),
            Duration.ofMinutes(30));
    public static final int MAX_ATTEMPTS = RETRY_DELAYS.size() + 1;

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Clock clock;

    public JobQueue(JdbcClient jdbc, JsonMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
    }

    /**
     * Enqueues a job inside the caller's transaction, so data and job commit together.
     * Returns empty on a duplicate {@code dedupKey}. The jobs_notify trigger wakes the worker.
     */
    public Optional<Long> enqueue(String type, Map<String, ?> payload, String dedupKey) {
        return jdbc.sql("""
                INSERT INTO jobs (type, payload, run_at, dedup_key)
                VALUES (:type, CAST(:payload AS jsonb), :now, :dedup)
                ON CONFLICT (dedup_key) DO NOTHING
                RETURNING id
                """)
                .param("type", type)
                .param("payload", json.writeValueAsString(payload))
                .param("now", now())
                .param("dedup", dedupKey)
                .query(Long.class)
                .optional();
    }

    /**
     * Queues a frequent recurring job on one reused row (dedup key = type): a finished run is set PENDING again,
     * a pending or running one is left alone. Keeps a per-minute job from adding a row every minute.
     */
    public void rearm(String type) {
        jdbc.sql("""
                INSERT INTO jobs (type, run_at, dedup_key) VALUES (:type, :now, :type)
                ON CONFLICT (dedup_key) DO UPDATE
                    SET status = 'PENDING', run_at = :now, attempts = 0, locked_until = NULL, last_error = NULL,
                        claim_token = NULL, finished_at = NULL
                    WHERE jobs.status IN ('DONE', 'FAILED')
                """)
                .param("type", type)
                .param("now", now())
                .update();
    }

    /** Whether a job of this type with this parameter is pending or running. */
    public boolean hasOpen(String type, String payloadKey, Object payloadValue) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM jobs
                               WHERE type = :type AND status IN ('PENDING', 'RUNNING')
                                 AND (CAST(:key AS text) IS NULL OR payload ->> :key = :value))
                """)
                .param("type", type)
                .param("key", payloadKey)
                .param("value", payloadValue == null ? null : String.valueOf(payloadValue))
                .query(Boolean.class)
                .single();
    }

    /** Claims one due job; empty when there is none. */
    public Optional<Job> claim() {
        OffsetDateTime now = now();
        return jdbc.sql("""
                UPDATE jobs SET status = 'RUNNING', locked_until = :lock, attempts = attempts + 1, claim_token = gen_random_uuid(), finished_at = NULL
                WHERE id = (SELECT id FROM jobs
                            WHERE (status = 'PENDING' AND run_at <= :now)
                               OR (status = 'RUNNING' AND locked_until < :now AND attempts < :max)
                            ORDER BY run_at, id
                            FOR UPDATE SKIP LOCKED
                            LIMIT 1)
                RETURNING id, type, payload::text AS payload, attempts, claim_token
                """)
                .param("now", now)
                .param("lock", now.plus(LOCK))
                .param("max", MAX_ATTEMPTS)
                .query((rs, i) -> new Job(rs.getLong("id"), rs.getString("type"),
                        json.readTree(rs.getString("payload")), rs.getInt("attempts"), rs.getObject("claim_token", UUID.class)))
                .optional();
    }

    /** Fails expired RUNNING jobs that have no attempts left. */
    public int failExpired() {
        return jdbc.sql("""
                UPDATE jobs SET status = 'FAILED', locked_until = NULL, claim_token = NULL, finished_at = :now,
                                last_error = 'Quá thời gian xử lý ở lần thử cuối'
                WHERE status = 'RUNNING' AND locked_until < :now AND attempts >= :max
                """)
                .param("now", now())
                .param("max", MAX_ATTEMPTS)
                .update();
    }

    /** A worker that has lost its lease must never overwrite its successor's status. */
    private static final String OWNED = " WHERE id = :id AND status = 'RUNNING' AND claim_token = :token";

    public boolean renew(Job job) {
        OffsetDateTime now = now();
        return jdbc.sql("UPDATE jobs SET locked_until = :until" + OWNED + " AND locked_until > :now")
                .param("until", now.plus(LOCK)).param("now", now)
                .param("id", job.id()).param("token", job.claimToken()).update() == 1;
    }

    public boolean complete(Job job) {
        return finish(job, "DONE", null, null);
    }

    public boolean fail(Job job, String error, boolean retryable) {
        String message = error == null ? "Lỗi không rõ" : error.length() > 2000 ? error.substring(0, 2000) : error;
        if (retryable && job.attempts() < MAX_ATTEMPTS) {
            return finish(job, "PENDING", message, now().plus(RETRY_DELAYS.get(job.attempts() - 1)));
        }
        return finish(job, "FAILED", message, null);
    }

    private boolean finish(Job job, String status, String error, OffsetDateTime retryAt) {
        return jdbc.sql("""
                UPDATE jobs SET status = :status, claim_token = NULL, locked_until = NULL,
                    last_error = :error, run_at = coalesce(:retryAt, run_at), finished_at = :finished
                """ + OWNED)
                .param("status", status).param("error", error).param("retryAt", retryAt)
                .param("finished", retryAt == null ? now() : null)
                .param("id", job.id()).param("token", job.claimToken()).update() == 1;
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }
}
