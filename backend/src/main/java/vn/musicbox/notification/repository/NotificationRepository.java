package vn.musicbox.notification.repository;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.musicbox.notification.dto.NotificationDtos.NotificationView;

@Repository
public class NotificationRepository {

    private final JdbcClient jdbc;

    public NotificationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<NotificationView> latest(long userId, int limit) {
        return jdbc.sql("""
                SELECT id, type, content, link, created_at, read_at FROM notifications
                WHERE user_id = ? ORDER BY created_at DESC, id DESC LIMIT ?
                """)
                .params(userId, limit)
                .query((rs, i) -> new NotificationView(rs.getLong("id"), rs.getString("type"), rs.getString("content"),
                        rs.getString("link"), rs.getObject("created_at", OffsetDateTime.class),
                        rs.getObject("read_at", OffsetDateTime.class)))
                .list();
    }

    public long unread(long userId) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE user_id = ? AND read_at IS NULL")
                .param(userId).query(Long.class).single();
    }

    /** False when the notification is not the user's. */
    public boolean markRead(long userId, long id, OffsetDateTime at) {
        return jdbc.sql("UPDATE notifications SET read_at = coalesce(read_at, ?) WHERE id = ? AND user_id = ?")
                .params(at, id, userId).update() == 1;
    }

    public int markAllRead(long userId, OffsetDateTime at) {
        return jdbc.sql("UPDATE notifications SET read_at = ? WHERE user_id = ? AND read_at IS NULL")
                .params(at, userId).update();
    }
}
