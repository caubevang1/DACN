package vn.musicbox.notification.telegram;

import java.util.List;

/** The few Telegram Bot API calls the worker makes; swapped for a fake in tests. */
public interface TelegramApi {

    /** A text message sent to the bot. */
    record Update(long updateId, long chatId, String username, String text) {
    }

    /** Whether TELEGRAM_BOT_TOKEN is set. */
    boolean configured();

    void sendMessage(long chatId, String text);

    /** Long polling: waits up to {@code timeoutSeconds} for updates after {@code offset}. */
    List<Update> getUpdates(long offset, int timeoutSeconds);
}
