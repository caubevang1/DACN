package vn.musicbox.worker;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import vn.musicbox.job.Job;
import vn.musicbox.job.JobHandler;

/** Loại tác vụ "test" để kiểm tra hàng đợi: hành vi do test đặt. */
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
