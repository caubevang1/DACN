package vn.musicbox.notification.channel;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import vn.musicbox.notification.telegram.TelegramApi;

/** Telegram message to the user's linked chat; SKIPPED without a bot token or a linked chat. */
@Component
@Profile("worker")
@Order(2)
public class TelegramChannel implements NotificationChannel {

    private final TelegramApi telegram;
    private final String publicUrl;

    public TelegramChannel(TelegramApi telegram,
            @Value("${musicbox.public-url:http://localhost:3000}") String publicUrl) {
        this.telegram = telegram;
        this.publicUrl = publicUrl.replaceAll("/+$", "");
    }

    @Override
    public String name() {
        return "telegram";
    }

    @Override
    public String send(Delivery d) {
        if (!telegram.configured() || d.telegramChatId() == null) {
            return SKIPPED;
        }
        String text = d.title() + "\n\n" + d.content() + "\n\n" + publicUrl
                + (d.link() != null ? d.link() : "/notifications");
        try {
            telegram.sendMessage(d.telegramChatId(), text);
        } catch (RuntimeException e) {
            throw new ChannelFailure(e.getMessage(), e);
        }
        return SENT;
    }
}
