package vn.musicbox.notification.service;

import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobTypes;

/**
 * Creates an in-app notification and queues its delivery (email, Web Push, Telegram) in the caller's transaction.
 * Used by the API server and the worker (both may insert notifications and jobs).
 */
@Component
public class Notifier {

    public static final String CHANGES_TO_CONFIRM = "CHANGES_TO_CONFIRM";
    public static final String NEW_BOOKING = "NEW_BOOKING";
    public static final String BOOKING_REMINDER = "BOOKING_REMINDER";
    public static final String BOOKING_CONFIRMED = "BOOKING_CONFIRMED";
    public static final String BOOKING_CANCELLED = "BOOKING_CANCELLED";
    /** In the app only: the request waits for the venue. */
    public static final String BOOKING_PENDING = "BOOKING_PENDING";
    /** In the app only: the booking ended. */
    public static final String BOOKING_COMPLETED = "BOOKING_COMPLETED";
    public static final String OTHER = "OTHER";

    /** Short title per type: email subject, push and Telegram heading. */
    private static final Map<String, String> TITLES = Map.of(
            CHANGES_TO_CONFIRM, "Có thay đổi chờ bạn xác nhận",
            NEW_BOOKING, "Có đơn đặt phòng mới",
            BOOKING_REMINDER, "Đơn đặt phòng đang chờ xác nhận",
            BOOKING_CONFIRMED, "Đơn đặt phòng đã được xác nhận",
            BOOKING_CANCELLED, "Đơn đặt phòng đã bị hủy");

    private final JdbcClient jdbc;
    private final JobQueue jobs;

    public Notifier(JdbcClient jdbc, JobQueue jobs) {
        this.jdbc = jdbc;
        this.jobs = jobs;
    }

    public static String title(String type) {
        return TITLES.getOrDefault(type, "Thông báo mới");
    }

    /** {@code link}: frontend path opened from the notification, may be null. */
    public long notify(long userId, String type, String content, Long proposalId, String link) {
        return notify(userId, type, content, null, proposalId, link);
    }

    public long notify(long userId, String type, String content, Long bookingId, Long proposalId, String link) {
        long id = insert(userId, type, content, bookingId, proposalId, link);
        jobs.enqueue(JobTypes.SEND_NOTIFICATION, Map.of("notificationId", id), JobTypes.SEND_NOTIFICATION + ":" + id);
        return id;
    }

    /** Shown in the app's notification list only: nothing is emailed, pushed or sent to Telegram. */
    public long notifyInApp(long userId, String type, String content, Long bookingId, String link) {
        return insert(userId, type, content, bookingId, null, link);
    }

    private long insert(long userId, String type, String content, Long bookingId, Long proposalId, String link) {
        return jdbc.sql("""
                INSERT INTO notifications (user_id, type, content, booking_id, proposal_id, link)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """)
                .params(userId, type, content, bookingId, proposalId, link)
                .query(Long.class)
                .single();
    }
}
