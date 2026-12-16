package vn.musicbox.job;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import jakarta.annotation.PreDestroy;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Claims and runs jobs: dispatches by {@code type}, records DONE or the error. */
@Component
@Profile("worker")
public class JobRunner {

    private static final Logger log = LoggerFactory.getLogger(JobRunner.class);

    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("job-lease").factory());
    private final JobQueue queue;
    private final Map<String, JobHandler> handlers;

    public JobRunner(JobQueue queue, List<JobHandler> handlers) {
        this.queue = queue;
        this.handlers = handlers.stream().collect(Collectors.toMap(JobHandler::type, Function.identity()));
    }

    @PreDestroy
    void stop() {
        heartbeat.shutdownNow();
    }

    private void renew(Job job) {
        try {
            if (!queue.renew(job)) {
                log.warn("Job #{} no longer owns its lease", job.id());
            }
        } catch (RuntimeException e) {
            log.warn("Could not renew job #{}", job.id(), e);
        }
    }

    /** Runs one job; false when nothing is due. */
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
        long interval = JobQueue.LOCK.toSeconds() / 3;
        var task = heartbeat.scheduleAtFixedRate(() -> renew(job), interval, interval, TimeUnit.SECONDS);
        try {
            handler.handle(job);
            if (!queue.complete(job)) return true;
            log.info("Job {} #{} done in {} ms", job.type(), job.id(), (System.nanoTime() - started) / 1_000_000);
        } catch (JobFailedException e) {
            log.warn("Job {} #{} failed (attempt {}): {}", job.type(), job.id(), job.attempts(), e.getMessage());
            queue.fail(job, e.getMessage(), e.retryable());
        } catch (RuntimeException e) {
            // unexpected errors (network, database) are treated as transient
            log.warn("Job {} #{} failed (attempt {})", job.type(), job.id(), job.attempts(), e);
            queue.fail(job, e.getClass().getSimpleName() + ": " + e.getMessage(), true);
        } finally {
            task.cancel(false);
        }
        return true;
    }

    /** Runs until no job is due; returns the number of jobs run. */
    public int runPending() {
        queue.failExpired();
        int count = 0;
        while (runOne()) {
            count++;
        }
        return count;
    }
}
