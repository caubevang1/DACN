package vn.musicbox.notification.telegram;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Answers a message sent to the bot. {@code /start <code>} (from the account page's t.me link) links the chat to
 * the user holding that unexpired one-time code; the chat is unlinked from any other user first.
 */
@Component
@Profile("worker")
public class TelegramLinker {

    private static final Pattern START = Pattern.compile("^/start(?:@\\w+)?(?:\\s+(\\S+))?\\s*$");

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    public TelegramLinker(JdbcClient jdbc, TransactionTemplate tx, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    /** Reply text for a message, or empty when the bot stays silent. {@code username}: sender's @name, may be null. */
    public Optional<String> handle(long chatId, String username, String text) {
        Matcher m = START.matcher(text == null ? "" : text.trim());
        if (!m.matches()) {
            return Optional.of("Bot này chỉ gửi thông báo của Music Box Hà Nội. Để liên kết, vào trang Tài khoản "
                    + "trên website và bấm \"Kết nối Telegram\".");
        }
        String code = m.group(1);
        if (code == null) {
            return Optional.of("Chào bạn! Để nhận thông báo đặt phòng tại đây, vào trang Tài khoản trên website "
                    + "và bấm \"Kết nối Telegram\".");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        Optional<String> name = tx.execute(s -> {
            boolean valid = jdbc.sql("""
                    SELECT EXISTS (SELECT 1 FROM users WHERE telegram_link_code = ? AND telegram_link_expires_at > ?)
                    """).params(code, now).query(Boolean.class).single();
            if (!valid) {
                return Optional.<String>empty();
            }
            jdbc.sql("UPDATE users SET telegram_chat_id = NULL, telegram_username = NULL WHERE telegram_chat_id = ?")
                    .param(chatId).update();
            return jdbc.sql("""
                    UPDATE users SET telegram_chat_id = ?, telegram_username = ?,
                                     telegram_link_code = NULL, telegram_link_expires_at = NULL
                    WHERE telegram_link_code = ? AND telegram_link_expires_at > ?
                    RETURNING display_name
                    """).params(chatId, username, code, now).query(String.class).optional();
        });
        return Optional.of(name
                .map(n -> "Đã liên kết với tài khoản " + n + ". Bạn sẽ nhận thông báo đặt phòng tại đây.")
                .orElse("Mã liên kết không hợp lệ hoặc đã hết hạn. Vào trang Tài khoản và bấm \"Kết nối Telegram\" "
                        + "để lấy mã mới."));
    }
}
