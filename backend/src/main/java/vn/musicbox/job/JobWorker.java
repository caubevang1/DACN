package vn.musicbox.job;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Vòng lặp worker: {@code concurrency} luồng ảo nhận việc tới khi hết rồi ngủ.
 * Một kết nối riêng LISTEN kênh {@code jobs} (trigger jobs_notify) để đánh thức ngay khi có việc mới;
 * nếu lỡ thông báo (mất kết nối, việc hẹn giờ thử lại) thì vòng quét dự phòng mỗi {@code poll-interval}.
 */
@Component
@Profile("worker")
@ConditionalOnProperty(name = "musicbox.worker.enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(WorkerProperties.class)
public class JobWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(JobWorker.class);

    private final JobRunner runner;
    private final WorkerProperties props;
    private final JdbcConnectionDetails db;

    private final ReentrantLock lock = new ReentrantLock();
    private final Condition wakeUp = lock.newCondition();
    private final List<Thread> threads = new ArrayList<>();
    private volatile boolean running;
    private long signals;

    public JobWorker(JobRunner runner, WorkerProperties props, JdbcConnectionDetails db) {
        this.runner = runner;
        this.props = props;
        this.db = db;
    }

    @Override
    public void start() {
        running = true;
        threads.add(Thread.ofVirtual().name("jobs-listener").start(this::listen));
        for (int i = 1; i <= props.concurrency(); i++) {
            threads.add(Thread.ofVirtual().name("jobs-worker-" + i).start(this::work));
        }
        log.info("Worker nhận tác vụ: {} luồng, quét dự phòng mỗi {}", props.concurrency(), props.pollInterval());
    }

    @Override
    public void stop() {
        running = false;
        threads.forEach(Thread::interrupt);
        threads.clear();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void work() {
        long seen = -1;
        while (running) {
            try {
                runner.runPending();
            } catch (RuntimeException e) {
                log.warn("Lỗi khi nhận tác vụ", e);   // thường là mất kết nối cơ sở dữ liệu; thử lại ở lượt sau
            }
            lock.lock();
            try {
                if (seen == signals) {
                    wakeUp.await(props.pollInterval().toMillis(), TimeUnit.MILLISECONDS);
                }
                seen = signals;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } finally {
                lock.unlock();
            }
        }
    }

    private void signal() {
        lock.lock();
        try {
            signals++;
            wakeUp.signalAll();
        } finally {
            lock.unlock();
        }
    }

    private void listen() {
        while (running) {
            try (Connection conn = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword())) {
                try (Statement st = conn.createStatement()) {
                    st.execute("LISTEN jobs");
                }
                signal();   // vừa (kết nối lại): quét một lượt phòng lỡ việc trong lúc mất kết nối
                PGConnection pg = conn.unwrap(PGConnection.class);
                while (running) {
                    PGNotification[] notes = pg.getNotifications((int) props.pollInterval().toMillis());
                    if (notes != null && notes.length > 0) {
                        signal();
                    }
                }
            } catch (SQLException e) {
                if (!running) {
                    return;
                }
                log.warn("Mất kết nối LISTEN jobs, thử lại sau 5 giây: {}", e.getMessage());
                try {
                    Thread.sleep(5_000);
                } catch (InterruptedException ie) {
                    return;
                }
            }
        }
    }
}
