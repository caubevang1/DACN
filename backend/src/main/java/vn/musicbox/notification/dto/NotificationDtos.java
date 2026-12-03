package vn.musicbox.notification.dto;

import java.time.OffsetDateTime;
import java.util.List;

public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record NotificationView(long id, String type, String content, String link, OffsetDateTime createdAt,
            OffsetDateTime readAt) {
    }

    public record NotificationPage(List<NotificationView> items, long unread) {
    }
}
