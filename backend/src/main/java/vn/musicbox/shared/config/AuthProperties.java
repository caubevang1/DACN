package vn.musicbox.shared.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Auth settings: JWT signing key, token lifetimes, Secure flag of the refresh cookie. */
@ConfigurationProperties("musicbox.auth")
public record AuthProperties(
        String jwtSecret,
        String issuer,
        Duration accessTokenTtl,
        Duration refreshTokenTtl,
        boolean cookieSecure) {
}
