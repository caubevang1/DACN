package vn.musicbox.job;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * Hàng đợi tác vụ trên bảng {@code jobs}.
 * <ul>
 * <li>Nhận việc bằng một câu UPDATE ... FOR UPDATE SKIP LOCKED: nhiều worker chạy song song không nhận trùng.</li>
 * <li>Job RUNNING quá {@code locked_until} (worker chết giữa chừng) được nhận lại.</li>
 * <li>Lỗi tạm thời thử lại sau 1, 5, 30 phút; lần thứ tư vẫn lỗi thì FAILED.</li>
 * </ul>
 * Thời điểm lấy từ {@link Clock} của ứng dụng (không dùng now() của cơ sở dữ liệu) để test đặt được giờ.
 */
@Component
public class JobQueue {

    /** Thời gian giữ việc; quá hạn mà chưa xong thì coi như worker đã chết. */
    public static final Duration LOCK = Duration.ofMinutes(5);
    /** Khoảng chờ trước lần thử lại thứ 1, 2, 3. */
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
     * Thêm tác vụ (gọi trong transaction của nơi tạo dữ liệu để dữ liệu và tác vụ cùng thành công).
     * Trùng {@code dedupKey} thì không thêm, trả về empty. Trigger jobs_notify đánh thức worker.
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

    /** Có tác vụ loại này (cùng tham số) đang chờ hoặc đang chạy không. */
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

    /** Nhận một việc đến hạn; empty nếu không còn việc. */
    public Optional<Job> claim() {
        OffsetDateTime now = now();
        return jdbc.sql("""
                UPDATE jobs SET status = 'RUNNING', locked_until = :lock, attempts = attempts + 1
                WHERE id = (SELECT id FROM jobs
                            WHERE (status = 'PENDING' AND run_at <= :now)
                               OR (status = 'RUNNING' AND locked_until < :now AND attempts < :max)
                            ORDER BY run_at, id
                            FOR UPDATE SKIP LOCKED
                            LIMIT 1)
                RETURNING id, type, payload::text AS payload, attempts
                """)
                .param("now", now)
                .param("lock", now.plus(LOCK))
                .param("max", MAX_ATTEMPTS)
                .query((rs, i) -> new Job(rs.getLong("id"), rs.getString("type"),
                        json.readTree(rs.getString("payload")), rs.getInt("attempts")))
                .optional();
    }

    /** Job RUNNING quá hạn mà đã hết lượt thử: chuyển FAILED (không nhận lại nữa). */
    public int failExpired() {
        return jdbc.sql("""
                UPDATE jobs SET status = 'FAILED', locked_until = NULL,
                                last_error = 'Quá thời gian xử lý ở lần thử cuối'
                WHERE status = 'RUNNING' AND locked_until < :now AND attempts >= :max
                """)
                .param("now", now())
                .param("max", MAX_ATTEMPTS)
                .update();
    }

    public void complete(long id) {
        jdbc.sql("UPDATE jobs SET status = 'DONE', locked_until = NULL, last_error = NULL WHERE id = ?")
                .param(id)
                .update();
    }

    /** Ghi lỗi: còn lượt và lỗi tạm thời thì hẹn chạy lại, nếu không thì FAILED. */
    public void fail(Job job, String error, boolean retryable) {
        String message = error == null ? "Lỗi không rõ" : error.length() > 2000 ? error.substring(0, 2000) : error;
        if (retryable && job.attempts() < MAX_ATTEMPTS) {
            jdbc.sql("""
                    UPDATE jobs SET status = 'PENDING', locked_until = NULL, last_error = :error, run_at = :runAt
                    WHERE id = :id
                    """)
                    .param("error", message)
                    .param("runAt", now().plus(RETRY_DELAYS.get(job.attempts() - 1)))
                    .param("id", job.id())
                    .update();
        } else {
            jdbc.sql("UPDATE jobs SET status = 'FAILED', locked_until = NULL, last_error = :error WHERE id = :id")
                    .param("error", message)
                    .param("id", job.id())
                    .update();
        }
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }
}
