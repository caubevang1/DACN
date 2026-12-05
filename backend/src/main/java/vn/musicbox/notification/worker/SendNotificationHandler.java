package vn.musicbox.notification.worker;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vn.musicbox.job.Job;
import vn.musicbox.job.JobFailedException;
import vn.musicbox.job.JobHandler;
import vn.musicbox.job.JobTypes;
import vn.musicbox.notification.channel.NotificationChannel;
import vn.musicbox.notification.channel.NotificationChannel.ChannelFailure;
import vn.musicbox.notification.channel.NotificationChannel.Delivery;
import vn.musicbox.notification.service.Notifier;

/**
 * Delivers a notification on every channel and records each result in {@code channel_status}.
 * A retry skips channels already SENT or SKIPPED, so a failing channel never repeats the others.
 * Payload: {@code {"notificationId": ...}}.
 */
@Component
@Profile("worker")
public class SendNotificationHandler implements JobHandler {

    private static final Logger log = LoggerFactory.getLogger(SendNotificationHandler.class);

    private final JdbcClient jdbc;
    private final List<NotificationChannel> channels;
    private final JsonMapper json;

    public SendNotificationHandler(JdbcClient jdbc, List<NotificationChannel> channels, JsonMapper json) {
        this.jdbc = jdbc;
        this.channels = channels;
        this.json = json;
    }

    @Override
    public String type() {
        return JobTypes.SEND_NOTIFICATION;
    }

    @Override
    public void handle(Job job) {
        deliver(job.longParam("notificationId"), c -> true);
    }

    /** Runs the selected channels; throws a retryable failure if any of them failed. */
    public void deliver(long notificationId, Predicate<NotificationChannel> which) {
        record Row(Delivery delivery, String status) {
        }
        Row row = jdbc.sql("""
                SELECT n.id, n.user_id, n.type, n.content, n.link, n.channel_status::text AS status,
                       u.email, u.display_name, u.telegram_chat_id
                FROM notifications n JOIN users u ON u.id = n.user_id
                WHERE n.id = ?
                """)
                .param(notificationId)
                .query((rs, i) -> new Row(new Delivery(rs.getLong("id"), rs.getLong("user_id"), rs.getString("type"),
                        Notifier.title(rs.getString("type")), rs.getString("content"), rs.getString("link"),
                        rs.getString("email"), rs.getString("display_name"),
                        rs.getObject("telegram_chat_id", Long.class)), rs.getString("status")))
                .optional()
                .orElseThrow(() -> JobFailedException.permanent("Không tìm thấy thông báo"));
        JsonNode done = json.readTree(row.status());

        ChannelFailure failure = null;
        for (NotificationChannel channel : channels) {
            String previous = done.path(channel.name()).asString("");
            if (!which.test(channel) || NotificationChannel.SENT.equals(previous)
                    || NotificationChannel.SKIPPED.equals(previous)) {
                continue;
            }
            String result;
            long started = System.nanoTime();
            try {
                result = channel.send(row.delivery());
            } catch (ChannelFailure e) {
                log.warn("Notification {} via {} failed: {}", notificationId, channel.name(), e.getMessage());
                result = NotificationChannel.FAILED;
                failure = e;
            }
            long ms = (System.nanoTime() - started) / 1_000_000;
            if (ms > 2000) {
                log.warn("Notification {} via {} took {} ms", notificationId, channel.name(), ms);
            }
            jdbc.sql("""
                    UPDATE notifications SET channel_status = channel_status || CAST(? AS jsonb) WHERE id = ?
                    """)
                    .params(json.writeValueAsString(Map.of(channel.name(), result)), notificationId)
                    .update();
        }
        if (failure != null) {
            throw JobFailedException.retryable(failure.getMessage(), failure);
        }
    }
}
