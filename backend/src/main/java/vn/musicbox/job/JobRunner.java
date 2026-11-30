package vn.musicbox.job;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Nhận và chạy tác vụ: tra handler theo {@code type}, ghi DONE hoặc lỗi. */
@Component
@Profile("worker")
public class JobRunner {

    private static final Logger log = LoggerFactory.getLogger(JobRunner.class);

    private final JobQueue queue;
    private final Map<String, JobHandler> handlers;

    public JobRunner(JobQueue queue, List<JobHandler> handlers) {
        this.queue = queue;
        this.handlers = handlers.stream().collect(Collectors.toMap(JobHandler::type, Function.identity()));
    }

    /** Chạy một việc; false nếu không còn việc đến hạn. */
    public boolean runOne() {
        Optional<Job> claimed = queue.claim();
        if (claimed.isEmpty()) {
            return false;
        }
        Job job = claimed.get();
        JobHandler handler = handlers.get(job.type());
        if (handler == null) {
            queue.fail(job, "Không có bộ xử lý cho loại tác vụ " + job.type(), false);
            return true;
        }
        long started = System.nanoTime();
        try {
            handler.handle(job);
            queue.complete(job.id());
            log.info("Tác vụ {} #{} xong sau {} ms", job.type(), job.id(), (System.nanoTime() - started) / 1_000_000);
        } catch (JobFailedException e) {
            log.warn("Tác vụ {} #{} lỗi (lần {}): {}", job.type(), job.id(), job.attempts(), e.getMessage());
            queue.fail(job, e.getMessage(), e.retryable());
        } catch (RuntimeException e) {
            // lỗi không lường trước (mạng, cơ sở dữ liệu): coi là tạm thời
            log.warn("Tác vụ {} #{} lỗi (lần {})", job.type(), job.id(), job.attempts(), e);
            queue.fail(job, e.getClass().getSimpleName() + ": " + e.getMessage(), true);
        }
        return true;
    }

    /** Chạy tới khi hết việc đến hạn; trả về số việc đã chạy. */
    public int runPending() {
        queue.failExpired();
        int count = 0;
        while (runOne()) {
            count++;
        }
        return count;
    }
}
