package vn.musicbox.notification.service;

import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobTypes;

/**
 * Creates an in-app notification and queues its email in the caller's transaction.
 * Used by the API server and the worker (both may insert notifications and jobs).
 */
@Component
public class Notifier {

    public static final String CHANGES_TO_CONFIRM = "CHANGES_TO_CONFIRM";
    public static final String OTHER = "OTHER";

    private final JdbcClient jdbc;
    private final JobQueue jobs;

    public Notifier(JdbcClient jdbc, JobQueue jobs) {
        this.jdbc = jdbc;
        this.jobs = jobs;
    }

    /** {@code link}: frontend path opened from the notification, may be null. */
    public long notify(long userId, String type, String content, Long proposalId, String link) {
        long id = jdbc.sql("""
                INSERT INTO notifications (user_id, type, content, proposal_id, link)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """)
                .params(userId, type, content, proposalId, link)
                .query(Long.class)
                .single();
        jobs.enqueue(JobTypes.SEND_EMAIL, Map.of("notificationId", id), JobTypes.SEND_EMAIL + ":" + id);
        return id;
    }
}
