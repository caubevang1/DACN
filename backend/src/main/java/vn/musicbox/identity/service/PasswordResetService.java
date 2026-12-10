package vn.musicbox.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.musicbox.identity.dto.AuthDtos.ResetPasswordRequest;
import vn.musicbox.identity.entity.User;
import vn.musicbox.identity.repository.UserRepository;
import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobTypes;
import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.shared.exception.ApiException;

/**
 * "Forgot password": queues an email with a one-time link (the worker creates the token), then sets a new password
 * from that link. The answer never reveals whether an email is registered.
 */
@Service
@Profile("api")
public class PasswordResetService {

    /** How long a link works; also the window in which repeated requests send only one email. */
    public static final Duration LINK_TTL = Duration.ofMinutes(30);
    private static final Duration RESEND_WINDOW = Duration.ofMinutes(2);

    private final UserRepository users;
    private final JdbcClient jdbc;
    private final JobQueue jobs;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokens;
    private final LoginThrottle throttle;
    private final AuditService audit;
    private final Clock clock;

    public PasswordResetService(UserRepository users, JdbcClient jdbc, JobQueue jobs, PasswordEncoder passwordEncoder,
            RefreshTokenService refreshTokens, LoginThrottle throttle, AuditService audit, Clock clock) {
        this.users = users;
        this.jdbc = jdbc;
        this.jobs = jobs;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokens = refreshTokens;
        this.throttle = throttle;
        this.audit = audit;
        this.clock = clock;
    }

    /** Queues the email for a registered address; requests within two minutes of each other send one email. */
    @Transactional
    public void requestLink(String email) {
        users.findByEmailIgnoreCase(email.trim()).ifPresent(user -> {
            long window = clock.millis() / RESEND_WINDOW.toMillis();
            jobs.enqueue(JobTypes.SEND_PASSWORD_RESET, Map.of("userId", user.getId()),
                    JobTypes.SEND_PASSWORD_RESET + ":" + user.getId() + ":" + window);
        });
    }

    /** Sets the new password, uses up every open link of the user and signs out all devices. */
    @Transactional
    public void reset(ResetPasswordRequest req) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        long userId = jdbc.sql("""
                SELECT user_id FROM password_resets
                WHERE token_hash = ? AND used_at IS NULL AND expires_at > ?
                FOR UPDATE
                """)
                .params(SecretTokens.hash(req.token().trim()), now)
                .query(Long.class)
                .optional()
                .orElseThrow(() -> ApiException.badRequest("RESET_LINK_INVALID",
                        "Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn. Hãy yêu cầu liên kết mới."));
        User user = users.findById(userId).orElseThrow(() -> ApiException.badRequest("RESET_LINK_INVALID",
                "Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn. Hãy yêu cầu liên kết mới."));
        user.changePassword(passwordEncoder.encode(req.newPassword()), now);
        jdbc.sql("UPDATE password_resets SET used_at = ? WHERE user_id = ? AND used_at IS NULL")
                .params(now, userId).update();
        int revoked = refreshTokens.revokeAll(userId);
        throttle.clear(user.getEmail());
        audit.record(userId, "PASSWORD_RESET", "user", userId, null, Map.of("sessionsRevoked", revoked));
    }
}
