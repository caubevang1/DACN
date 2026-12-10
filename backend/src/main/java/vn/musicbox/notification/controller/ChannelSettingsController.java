package vn.musicbox.notification.controller;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.security.CurrentUser;

/** Web Push subscriptions and Telegram linking of the current user (channels used by the worker). */
@RestController
@RequestMapping("/api")
@Validated
public class ChannelSettingsController {

    /** How long a t.me/<bot>?start=<code> link stays valid. */
    public static final Duration LINK_TTL = Duration.ofMinutes(15);
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcClient jdbc;
    private final Clock clock;
    private final String vapidPublicKey;
    private final String botUsername;

    public ChannelSettingsController(JdbcClient jdbc, Clock clock,
            @Value("${musicbox.push.public-key:}") String vapidPublicKey,
            @Value("${musicbox.telegram.bot-username:}") String botUsername) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.vapidPublicKey = vapidPublicKey.trim();
        this.botUsername = botUsername.trim().replaceFirst("^@", "");
    }

    // ---------------------------------------------------------------- Web Push

    /** {@code publicKey} null when Web Push is not configured. */
    public record PushKey(String publicKey) {
    }

    public record SubscriptionKeys(
            @NotBlank @Size(max = 200) @Pattern(regexp = "^[A-Za-z0-9_=-]+$") String p256dh,
            @NotBlank @Size(max = 100) @Pattern(regexp = "^[A-Za-z0-9_=-]+$") String auth) {
    }

    public record SubscriptionForm(
            @NotBlank @Size(max = 2048) @Pattern(regexp = "^https://\\S+$", message = "Endpoint không hợp lệ")
            String endpoint,
            @NotNull @Valid SubscriptionKeys keys) {
    }

    @GetMapping("/push/public-key")
    public PushKey publicKey() {
        return new PushKey(StringUtils.hasText(vapidPublicKey) ? vapidPublicKey : null);
    }

    /** Saves this browser's subscription; an endpoint moves to the latest user who registered it. */
    @PostMapping("/me/push-subscriptions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void subscribe(@Valid @RequestBody SubscriptionForm form) {
        if (!StringUtils.hasText(vapidPublicKey)) {
            throw ApiException.conflict("PUSH_NOT_CONFIGURED", "Máy chủ chưa bật thông báo đẩy");
        }
        jdbc.sql("""
                INSERT INTO push_subscriptions (user_id, endpoint, p256dh, auth) VALUES (?, ?, ?, ?)
                ON CONFLICT (endpoint) DO UPDATE
                    SET user_id = excluded.user_id, p256dh = excluded.p256dh, auth = excluded.auth
                """)
                .params(CurrentUser.id(), form.endpoint(), form.keys().p256dh(), form.keys().auth())
                .update();
    }

    @DeleteMapping("/me/push-subscriptions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsubscribe(@RequestParam @Size(max = 2048) String endpoint) {
        jdbc.sql("DELETE FROM push_subscriptions WHERE user_id = ? AND endpoint = ?")
                .params(CurrentUser.id(), endpoint).update();
    }

    // ---------------------------------------------------------------- Telegram

    public record TelegramStatus(boolean configured, boolean linked, String botUsername) {
    }

    public record TelegramLink(String url, OffsetDateTime expiresAt) {
    }

    @GetMapping("/me/telegram")
    public TelegramStatus telegram() {
        boolean linked = jdbc.sql("SELECT telegram_chat_id IS NOT NULL FROM users WHERE id = ?")
                .param(CurrentUser.id()).query(Boolean.class).single();
        return new TelegramStatus(StringUtils.hasText(botUsername), linked,
                StringUtils.hasText(botUsername) ? botUsername : null);
    }

    /** New one-time code; opening the link and pressing Start in Telegram links the chat (worker). */
    @PostMapping("/me/telegram/link")
    public TelegramLink link() {
        if (!StringUtils.hasText(botUsername)) {
            throw ApiException.conflict("TELEGRAM_NOT_CONFIGURED", "Máy chủ chưa cấu hình bot Telegram");
        }
        String code = code();
        OffsetDateTime expires = OffsetDateTime.now(clock).plus(LINK_TTL);
        jdbc.sql("UPDATE users SET telegram_link_code = ?, telegram_link_expires_at = ? WHERE id = ?")
                .params(code, expires, CurrentUser.id()).update();
        return new TelegramLink("https://t.me/" + botUsername + "?start=" + code, expires);
    }

    @DeleteMapping("/me/telegram")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlink() {
        jdbc.sql("""
                UPDATE users SET telegram_chat_id = NULL, telegram_username = NULL,
                                 telegram_link_code = NULL, telegram_link_expires_at = NULL
                WHERE id = ?
                """).param(CurrentUser.id()).update();
    }

    private static String code() {
        StringBuilder sb = new StringBuilder(24);
        for (int i = 0; i < 24; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }
}
