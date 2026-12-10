package vn.musicbox.identity.worker;

import java.time.Clock;
import java.time.OffsetDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import vn.musicbox.identity.service.PasswordResetService;
import vn.musicbox.identity.service.SecretTokens;
import vn.musicbox.job.Job;
import vn.musicbox.job.JobFailedException;
import vn.musicbox.job.JobHandler;
import vn.musicbox.job.JobTypes;

/** Creates a one-time password reset link and emails it; skipped (no link created) when SMTP is not configured. */
@Component
@Profile("worker")
public class PasswordResetMailHandler implements JobHandler {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetMailHandler.class);

    private final JdbcClient jdbc;
    private final ObjectProvider<JavaMailSender> mailer;
    private final Clock clock;
    private final String host;
    private final String from;
    private final String publicUrl;

    public PasswordResetMailHandler(JdbcClient jdbc, ObjectProvider<JavaMailSender> mailer, Clock clock,
            @Value("${spring.mail.host:}") String host,
            @Value("${musicbox.mail.from:no-reply@musicbox.local}") String from,
            @Value("${musicbox.public-url:http://localhost:3000}") String publicUrl) {
        this.jdbc = jdbc;
        this.mailer = mailer;
        this.clock = clock;
        this.host = host;
        this.from = from;
        this.publicUrl = publicUrl.replaceAll("/+$", "");
    }

    @Override
    public String type() {
        return JobTypes.SEND_PASSWORD_RESET;
    }

    @Override
    public void handle(Job job) {
        long userId = job.longParam("userId");
        JavaMailSender sender = mailer.getIfAvailable();
        if (!StringUtils.hasText(host) || sender == null) {
            log.warn("Password reset for user {} skipped: SMTP is not configured", userId);
            return;
        }
        record Recipient(String email, String displayName) {
        }
        Recipient to = jdbc.sql("SELECT email, display_name FROM users WHERE id = ?").param(userId)
                .query((rs, i) -> new Recipient(rs.getString("email"), rs.getString("display_name")))
                .optional().orElse(null);
        if (to == null) {
            return;                       // account deleted meanwhile
        }
        String token = SecretTokens.generate();
        OffsetDateTime expires = OffsetDateTime.now(clock).plus(PasswordResetService.LINK_TTL);
        jdbc.sql("INSERT INTO password_resets (user_id, token_hash, expires_at) VALUES (?, ?, ?)")
                .params(userId, SecretTokens.hash(token), expires).update();

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to.email());
        message.setSubject("[Music Box Hà Nội] Đặt lại mật khẩu");
        message.setText("Chào " + to.displayName() + ",\n\n"
                + "Bạn (hoặc ai đó) vừa yêu cầu đặt lại mật khẩu. Mở liên kết dưới đây trong "
                + PasswordResetService.LINK_TTL.toMinutes() + " phút để đặt mật khẩu mới:\n\n"
                + publicUrl + "/reset-password?token=" + token + "\n\n"
                + "Nếu không phải bạn, hãy bỏ qua email này: mật khẩu hiện tại vẫn giữ nguyên.\n");
        try {
            sender.send(message);
        } catch (MailException e) {
            throw JobFailedException.retryable("Gửi email đặt lại mật khẩu lỗi: " + e.getMessage(), e);
        }
    }
}
