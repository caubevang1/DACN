package vn.musicbox.worker;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import vn.musicbox.job.Job;
import vn.musicbox.job.JobHandler;

/** "test" job type for queue tests; behavior set by each test. */
public class TestJobHandler implements JobHandler {

    public volatile Consumer<Job> behavior = job -> { };
    public final AtomicInteger runs = new AtomicInteger();

    @Override
    public String type() {
        return "test";
    }

    @Override
    public void handle(Job job) {
        runs.incrementAndGet();
        behavior.accept(job);
    }
}
