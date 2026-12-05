package vn.musicbox.notification.channel;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;
import vn.musicbox.notification.channel.PushGateway.Subscription;

/**
 * Web Push to every browser the user subscribed. Gone subscriptions (404/410) are deleted.
 * SENT when at least one browser accepted; SKIPPED without VAPID keys or subscriptions.
 */
@Component
@Profile("worker")
@Order(1)
public class PushChannel implements NotificationChannel {

    private static final Logger log = LoggerFactory.getLogger(PushChannel.class);

    private final JdbcClient jdbc;
    private final PushGateway gateway;
    private final JsonMapper json;

    public PushChannel(JdbcClient jdbc, PushGateway gateway, JsonMapper json) {
        this.jdbc = jdbc;
        this.gateway = gateway;
        this.json = json;
    }

    @Override
    public String name() {
        return "push";
    }

    @Override
    public String send(Delivery d) {
        if (!gateway.configured()) {
            return SKIPPED;
        }
        List<Subscription> subs = jdbc.sql("SELECT id, endpoint, p256dh, auth FROM push_subscriptions WHERE user_id = ?")
                .param(d.userId())
                .query((rs, i) -> new Subscription(rs.getLong("id"), rs.getString("endpoint"), rs.getString("p256dh"),
                        rs.getString("auth")))
                .list();
        if (subs.isEmpty()) {
            return SKIPPED;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", d.title());
        body.put("body", d.content());
        body.put("link", d.link() != null ? d.link() : "/notifications");
        body.put("tag", "notification-" + d.id());
        byte[] payload = json.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);

        int accepted = 0;
        Exception lastError = null;
        for (Subscription s : subs) {
            try {
                int status = gateway.send(s, payload);
                if (status >= 200 && status < 300) {
                    accepted++;
                } else if (status == 404 || status == 410) {
                    jdbc.sql("DELETE FROM push_subscriptions WHERE id = ?").param(s.id()).update();
                    log.info("Push subscription {} removed: gone ({})", s.id(), status);
                } else {
                    lastError = new IllegalStateException("push service answered " + status);
                }
            } catch (Exception e) {
                lastError = e;
            }
        }
        if (accepted > 0) {
            return SENT;
        }
        if (lastError != null) {
            throw new ChannelFailure("Gửi Web Push lỗi: " + lastError.getMessage(), lastError);
        }
        return SKIPPED;     // every subscription was gone
    }
}
