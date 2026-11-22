package vn.musicbox.identity.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.musicbox.identity.entity.RefreshToken;
import vn.musicbox.identity.repository.RefreshTokenRepository;
import vn.musicbox.shared.config.AuthProperties;
import vn.musicbox.shared.exception.ApiException;

/**
 * Refresh token: chuỗi ngẫu nhiên 256 bit, chỉ lưu mã băm SHA-256.
 * Mỗi lần làm mới, token cũ bị thu hồi và cấp token mới (xoay vòng).
 * Token đã thu hồi bị dùng lại sau {@link #ROTATION_GRACE} được coi là bị đánh cắp:
 * thu hồi mọi phiên của người dùng đó.
 */
@Service
@Profile("api")
public class RefreshTokenService {

    /** Hai tab cùng làm mới một lúc: tab chậm hơn nhận lỗi nhẹ thay vì bị đăng xuất mọi nơi. */
    static final Duration ROTATION_GRACE = Duration.ofSeconds(60);

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository tokens;
    private final AuthProperties props;

    public RefreshTokenService(RefreshTokenRepository tokens, AuthProperties props) {
        this.tokens = tokens;
        this.props = props;
    }

    @Transactional
    public IssuedRefreshToken issue(long userId, String device) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        RefreshToken saved = tokens.save(new RefreshToken(userId, hash(raw), truncate(device),
                OffsetDateTime.now().plus(props.refreshTokenTtl())));
        return new IssuedRefreshToken(saved.getId(), raw);
    }

    /** Đổi token cũ lấy token mới. Ghi nhận thu hồi kể cả khi ném lỗi (noRollbackFor). */
    @Transactional(noRollbackFor = ApiException.class)
    public Rotation rotate(String raw, String device) {
        RefreshToken current = find(raw)
                .orElseThrow(() -> invalid("REFRESH_TOKEN_INVALID"));
        OffsetDateTime now = OffsetDateTime.now();
        if (current.isRevoked()) {
            OffsetDateTime revokedAt = current.getRevokedAt();
            if (revokedAt.isAfter(now.minus(ROTATION_GRACE))) {
                boolean rotated = tokens.existsReplacement(current.getUserId(), current.getId(),
                        revokedAt, revokedAt.plusSeconds(5));
                throw invalid(rotated ? "REFRESH_TOKEN_ROTATED" : "REFRESH_TOKEN_REVOKED");
            }
            int revoked = tokens.revokeAllForUser(current.getUserId(), null, now);
            log.warn("Refresh token đã thu hồi bị dùng lại: thu hồi {} phiên của người dùng {}",
                    revoked, current.getUserId());
            throw invalid("REFRESH_TOKEN_REUSED");
        }
        if (!current.getExpiresAt().isAfter(now)) {
            throw invalid("REFRESH_TOKEN_EXPIRED");
        }
        current.revoke(now);
        IssuedRefreshToken next = issue(current.getUserId(), device);
        return new Rotation(current.getUserId(), next);
    }

    /** Đăng xuất trên thiết bị hiện tại. Token không tồn tại thì bỏ qua. */
    @Transactional
    public void revoke(String raw) {
        find(raw).ifPresent(t -> t.revoke(OffsetDateTime.now()));
    }

    /** Thu hồi mọi phiên của người dùng, trừ phiên đang dùng (nếu có). */
    @Transactional
    public int revokeAllExcept(long userId, String keepRaw) {
        Long keepId = find(keepRaw).filter(t -> t.getUserId() == userId).map(RefreshToken::getId).orElse(null);
        return tokens.revokeAllForUser(userId, keepId, OffsetDateTime.now());
    }

    private Optional<RefreshToken> find(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        return tokens.findByTokenHash(hash(raw));
    }

    static String hash(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String truncate(String device) {
        if (device == null) {
            return null;
        }
        return device.length() <= 200 ? device : device.substring(0, 200);
    }

    private static ApiException invalid(String code) {
        return ApiException.unauthorized(code, "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại");
    }

    public record IssuedRefreshToken(long id, String raw) {
    }

    public record Rotation(long userId, IssuedRefreshToken token) {
    }
}
