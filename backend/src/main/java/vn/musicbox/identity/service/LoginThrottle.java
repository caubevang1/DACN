package vn.musicbox.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.security.RateLimiter;

/**
 * Stops password guessing: failed logins are counted per email and per client IP. The IP limit is higher because
 * many people can share one address. Unknown emails count too, so the answer does not reveal registered ones.
 */
@Component
@Profile("api")
public class LoginThrottle {

    public static final int FAILURES_PER_EMAIL = 10;
    public static final int FAILURES_PER_IP = 50;
    public static final Duration WINDOW = Duration.ofMinutes(15);

    private final RateLimiter byEmail;
    private final RateLimiter byIp;

    public LoginThrottle(Clock clock) {
        this.byEmail = new RateLimiter(clock, FAILURES_PER_EMAIL, WINDOW);
        this.byIp = new RateLimiter(clock, FAILURES_PER_IP, WINDOW);
    }

    /** 429 TOO_MANY_LOGINS once either limit is used up. */
    public void check(String email, String ip) {
        if (byEmail.exhausted(key(email)) || byIp.exhausted(ip)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_LOGINS",
                    "Đăng nhập sai quá nhiều lần. Vui lòng thử lại sau " + WINDOW.toMinutes() + " phút.");
        }
    }

    public void failed(String email, String ip) {
        byEmail.allow(key(email));
        byIp.allow(ip);
    }

    /** After a successful login or a password reset. */
    public void clear(String email) {
        byEmail.forget(key(email));
    }

    private static String key(String email) {
        return email.toLowerCase(Locale.ROOT);
    }
}
