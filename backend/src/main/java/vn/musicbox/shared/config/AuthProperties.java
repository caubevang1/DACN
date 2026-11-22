package vn.musicbox.shared.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Cấu hình đăng nhập: khóa ký JWT, thời hạn token, cờ Secure của cookie refresh. */
@ConfigurationProperties("musicbox.auth")
public record AuthProperties(
        String jwtSecret,
        String issuer,
        Duration accessTokenTtl,
        Duration refreshTokenTtl,
        boolean cookieSecure) {
}
