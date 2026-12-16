package vn.musicbox.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

import vn.musicbox.MutableClock;
import vn.musicbox.job.JobFailedException;
import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobRunner;
import vn.musicbox.job.JobWorker;
import vn.musicbox.job.WorkerProperties;

@WorkerIntegrationTest
class JobQueueTests {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 10, 0);

    @Autowired
    JobQueue queue;

    @Autowired
    JobRunner runner;

    @Autowired
    TestJobHandler handler;

    @Autowired
    MutableClock clock;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    JdbcConnectionDetails connection;

    private JdbcClient owner;

    @BeforeEach
    void setUp() {
        owner = WorkerSupport.owner(postgres);
        owner.sql("DELETE FROM jobs").update();
        clock.set(NOW);
        handler.behavior = job -> { };
        handler.runs.set(0);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void concurrentClaimsNeverTakeTheSameJob() throws Exception {
        queue.enqueue("test", Map.of("n", 1), null);
        queue.enqueue("test", Map.of("n", 2), null);
        CountDownLatch claimed = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        // first thread claims a job and holds the row lock (transaction still open)
        CompletableFuture<Long> first = CompletableFuture.supplyAsync(() -> tx.execute(s -> {
            long id = queue.claim().orElseThrow().id();
            claimed.countDown();
            await(release);
            return id;
        }));
        assertThat(claimed.await(10, TimeUnit.SECONDS)).isTrue();
        long second = queue.claim().orElseThrow().id();
        release.countDown();

        assertThat(first.get(10, TimeUnit.SECONDS)).isNotEqualTo(second);
        assertThat(queue.claim()).isEmpty();   // both RUNNING, lease not expired
    }

    @Test
    void failedJobsRetryAfter1And5And30MinutesThenFail() {
        handler.behavior = job -> {
            throw JobFailedException.retryable("Gemini quá tải", null);
        };
        long id = queue.enqueue("test", Map.of(), null).orElseThrow();

        assertThat(runner.runPending()).isEqualTo(1);
        assertJob(id, "PENDING", 1, NOW.plusMinutes(1));
        assertThat(runner.runPending()).isZero();      // retry not due yet

        clock.set(NOW.plusMinutes(1));
        runner.runPending();
        assertJob(id, "PENDING", 2, NOW.plusMinutes(1 + 5));

        clock.set(NOW.plusMinutes(6));
        runner.runPending();
        assertJob(id, "PENDING", 3, NOW.plusMinutes(6 + 30));

        clock.set(NOW.plusMinutes(36));
        runner.runPending();
        assertThat(status(id)).isEqualTo("FAILED");
        assertThat(handler.runs.get()).isEqualTo(JobQueue.MAX_ATTEMPTS);
        assertThat(lastError(id)).isEqualTo("Gemini quá tải");
    }

    @Test
    void permanentFailureStopsImmediately() {
        handler.behavior = job -> {
            throw JobFailedException.permanent("Nguồn không có ảnh");
        };
        long id = queue.enqueue("test", Map.of(), null).orElseThrow();
        runner.runPending();
        assertThat(status(id)).isEqualTo("FAILED");
        assertThat(handler.runs.get()).isEqualTo(1);
    }

    @Test
    void unexpectedErrorsAreRetried() {
        handler.behavior = job -> {
            throw new IllegalStateException("network down");
        };
        long id = queue.enqueue("test", Map.of(), null).orElseThrow();
        runner.runPending();
        assertThat(status(id)).isEqualTo("PENDING");
        assertThat(lastError(id)).isEqualTo("IllegalStateException: network down");
    }

    @Test
    void unknownTypeFailsWithoutRetry() {
        long id = queue.enqueue("khong_co_loai_nay", Map.of(), null).orElseThrow();
        runner.runPending();
        assertThat(status(id)).isEqualTo("FAILED");
        assertThat(lastError(id)).contains("khong_co_loai_nay");
    }

    @Test
    void stuckRunningJobsAreReclaimedOrFailed() {
        OffsetDateTime expired = OffsetDateTime.of(NOW.minusMinutes(1), OffsetDateTime.now(clock).getOffset());
        long stuck = owner.sql("""
                INSERT INTO jobs (type, status, attempts, run_at, locked_until)
                VALUES ('test', 'RUNNING', 1, ?, ?) RETURNING id""")
                .params(expired.minusMinutes(10), expired).query(Long.class).single();
        long exhausted = owner.sql("""
                INSERT INTO jobs (type, status, attempts, run_at, locked_until)
                VALUES ('test', 'RUNNING', ?, ?, ?) RETURNING id""")
                .params(JobQueue.MAX_ATTEMPTS, expired.minusMinutes(10), expired).query(Long.class).single();

        runner.runPending();

        assertThat(status(stuck)).isEqualTo("DONE");
        assertThat(owner.sql("SELECT attempts FROM jobs WHERE id = ?").param(stuck).query(Integer.class).single())
                .isEqualTo(2);
        assertThat(status(exhausted)).isEqualTo("FAILED");
        assertThat(lastError(exhausted)).contains("Quá thời gian");
    }

    @Test
    void reclaimedJobIgnoresOldWorkersEvenAfterCompletion() {
        long id = queue.enqueue("test", Map.of(), null).orElseThrow();
        var first = queue.claim().orElseThrow();
        clock.set(NOW.plusMinutes(4));
        assertThat(queue.renew(first)).isTrue();
        clock.set(NOW.plusMinutes(6));
        assertThat(queue.claim()).isEmpty();
        clock.set(NOW.plusMinutes(10));
        var second = queue.claim().orElseThrow();
        assertThat(queue.renew(first)).isFalse();
        assertThat(queue.complete(first)).isFalse();
        assertThat(queue.fail(first, "late", false)).isFalse();
        assertThat(status(id)).isEqualTo("RUNNING");
        assertThat(queue.complete(second)).isTrue();
        assertThat(queue.fail(first, "late", true)).isFalse();
        assertThat(status(id)).isEqualTo("DONE");
    }

    @Test
    void dedupKeyPreventsDuplicateJobs() {
        assertThat(queue.enqueue("test", Map.of(), "test:1")).isPresent();
        assertThat(queue.enqueue("test", Map.of(), "test:1")).isEmpty();
    }

    @Test
    void listenWakesTheWorkerWithoutWaitingForThePoll() throws Exception {
        JobWorker worker = new JobWorker(runner, new WorkerProperties(true, 1, Duration.ofSeconds(60)), connection);
        worker.start();
        try {
            Thread.sleep(500);   // let the worker do its first poll and wait for notifications
            long id = owner.sql("INSERT INTO jobs (type, run_at) VALUES ('test', ?) RETURNING id")
                    .param(OffsetDateTime.now(clock)).query(Long.class).single();
            long deadline = System.currentTimeMillis() + 5_000;
            while (!"DONE".equals(status(id)) && System.currentTimeMillis() < deadline) {
                Thread.sleep(50);
            }
            assertThat(status(id)).isEqualTo("DONE");     // much faster than the 60 s poll
        } finally {
            worker.stop();
        }
    }

    private void assertJob(long id, String status, int attempts, LocalDateTime runAt) {
        Map<String, Object> row = owner.sql("SELECT status, attempts, run_at FROM jobs WHERE id = ?").param(id)
                .query().singleRow();
        assertThat(row.get("status")).isEqualTo(status);
        assertThat(((Number) row.get("attempts")).intValue()).isEqualTo(attempts);
        OffsetDateTime actual = owner.sql("SELECT run_at FROM jobs WHERE id = ?").param(id)
                .query(OffsetDateTime.class).single();
        assertThat(actual.toInstant()).isEqualTo(runAt.atZone(MutableClock.ZONE).toInstant());
    }

    private String status(long id) {
        return owner.sql("SELECT status FROM jobs WHERE id = ?").param(id).query(String.class).single();
    }

    private String lastError(long id) {
        return owner.sql("SELECT last_error FROM jobs WHERE id = ?").param(id).query(String.class).single();
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
