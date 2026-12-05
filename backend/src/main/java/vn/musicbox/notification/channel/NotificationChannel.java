package vn.musicbox.notification.channel;

/**
 * One delivery channel of a notification (worker). The result goes to {@code notifications.channel_status.<name>}.
 */
public interface NotificationChannel {

    String SENT = "SENT";
    String SKIPPED = "SKIPPED";
    String FAILED = "FAILED";

    /** Key in channel_status: email, push, telegram. */
    String name();

    /**
     * Delivers; returns SENT, or SKIPPED when the channel is not configured or the user has not enabled it.
     * Throws {@link ChannelFailure} when delivery failed and a retry may succeed.
     */
    String send(Delivery delivery);

    /** What a channel needs to deliver one notification. {@code link}: frontend path, may be null. */
    record Delivery(long id, long userId, String type, String title, String content, String link, String email,
            String displayName, Long telegramChatId) {
    }

    class ChannelFailure extends RuntimeException {

        public ChannelFailure(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
