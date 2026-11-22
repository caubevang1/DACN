package vn.musicbox.identity.controller;

import java.time.Duration;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import vn.musicbox.shared.config.AuthProperties;

/**
 * Cookie chứa refresh token: HttpOnly (JavaScript không đọc được), SameSite=Strict (chống CSRF),
 * chỉ gửi kèm các yêu cầu tới /api/auth.
 */
@Component
@Profile("api")
public class RefreshCookie {

    public static final String NAME = "mb_refresh";
    private static final String PATH = "/api/auth";

    private final AuthProperties props;

    public RefreshCookie(AuthProperties props) {
        this.props = props;
    }

    public String set(String rawToken) {
        return build(rawToken, props.refreshTokenTtl()).toString();
    }

    public String clear() {
        return build("", Duration.ZERO).toString();
    }

    public static String headerName() {
        return HttpHeaders.SET_COOKIE;
    }

    private ResponseCookie build(String value, Duration maxAge) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(props.cookieSecure())
                .sameSite("Strict")
                .path(PATH)
                .maxAge(maxAge)
                .build();
    }
}
