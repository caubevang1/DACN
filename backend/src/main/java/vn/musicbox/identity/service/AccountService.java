package vn.musicbox.identity.service;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.musicbox.identity.dto.AuthDtos.AuthResponse;
import vn.musicbox.identity.dto.AuthDtos.ChangePasswordRequest;
import vn.musicbox.identity.dto.AuthDtos.LoginRequest;
import vn.musicbox.identity.dto.AuthDtos.RegisterRequest;
import vn.musicbox.identity.dto.AuthDtos.UpdateProfileRequest;
import vn.musicbox.identity.dto.AuthDtos.UserResponse;
import vn.musicbox.identity.entity.User;
import vn.musicbox.identity.repository.UserRepository;
import vn.musicbox.owner.service.OwnerAccess;
import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.shared.exception.ApiException;

@Service
@Profile("api")
public class AccountService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenService accessTokens;
    private final RefreshTokenService refreshTokens;
    private final LoginThrottle throttle;
    private final OwnerAccess ownerAccess;
    private final AuditService audit;
    /** Checked against a dummy hash for unknown emails so response time does not reveal registered emails. */
    private final String dummyHash;

    public AccountService(UserRepository users, PasswordEncoder passwordEncoder, AccessTokenService accessTokens,
            RefreshTokenService refreshTokens, LoginThrottle throttle, OwnerAccess ownerAccess,
            AuditService audit) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.accessTokens = accessTokens;
        this.refreshTokens = refreshTokens;
        this.throttle = throttle;
        this.ownerAccess = ownerAccess;
        this.audit = audit;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
    }

    @Transactional
    public Session register(RegisterRequest req, String device) {
        String email = req.email().trim();
        if (users.existsByEmailIgnoreCase(email)) {
            throw emailTaken();
        }
        User user;
        try {
            user = users.saveAndFlush(new User(email, passwordEncoder.encode(req.password()),
                    req.displayName().trim(), blankToNull(req.phone())));
        } catch (DataIntegrityViolationException e) {
            throw emailTaken();          // concurrent sign-ups with the same email
        }
        return startSession(user, device);
    }

    @Transactional
    public Session login(LoginRequest req, String device, String ip) {
        String email = req.email().trim();
        throttle.check(email, ip);
        User user = users.findByEmailIgnoreCase(email).orElse(null);
        String hash = user != null ? user.getPasswordHash() : dummyHash;
        boolean matches = passwordEncoder.matches(req.password(), hash);
        if (user == null || !matches) {
            throttle.failed(email, ip);
            throw ApiException.unauthorized("INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng");
        }
        throttle.clear(email);
        return startSession(user, device);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public Session refresh(String rawRefreshToken, String device) {
        RefreshTokenService.Rotation rotation = refreshTokens.rotate(rawRefreshToken, device);
        User user = users.findById(rotation.userId())
                .orElseThrow(() -> ApiException.unauthorized("REFRESH_TOKEN_INVALID", "Phiên đăng nhập không hợp lệ"));
        return new Session(response(user), rotation.token().raw());
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        refreshTokens.revoke(rawRefreshToken);
    }

    /** Signs out every device, this one included. */
    @Transactional
    public void logoutEverywhere(long userId) {
        int revoked = refreshTokens.revokeAll(userId);
        audit.record(userId, "LOGGED_OUT_EVERYWHERE", "user", userId, null, Map.of("sessionsRevoked", revoked));
    }

    @Transactional(readOnly = true)
    public UserResponse me(long userId) {
        return toResponse(load(userId));
    }

    @Transactional
    public UserResponse updateProfile(long userId, UpdateProfileRequest req) {
        User user = load(userId);
        Map<String, Object> before = profileSnapshot(user);
        user.setDisplayName(req.displayName().trim());
        user.setPhone(blankToNull(req.phone()));
        Map<String, Object> after = profileSnapshot(user);
        if (!before.equals(after)) {
            audit.record(userId, "PROFILE_UPDATED", "user", userId, before, after);
        }
        return toResponse(user);
    }

    /** Requires the current password; signs out every other device. */
    @Transactional
    public void changePassword(long userId, ChangePasswordRequest req, String currentRefreshToken) {
        User user = load(userId);
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("WRONG_PASSWORD", "Mật khẩu hiện tại không đúng");
        }
        if (passwordEncoder.matches(req.newPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("SAME_PASSWORD", "Mật khẩu mới phải khác mật khẩu hiện tại");
        }
        user.changePassword(passwordEncoder.encode(req.newPassword()), OffsetDateTime.now());
        int revoked = refreshTokens.revokeAllExcept(userId, currentRefreshToken);
        audit.record(userId, "PASSWORD_CHANGED", "user", userId, null, Map.of("otherSessionsRevoked", revoked));
    }

    private Session startSession(User user, String device) {
        RefreshTokenService.IssuedRefreshToken refresh = refreshTokens.issue(user.getId(), device);
        return new Session(response(user), refresh.raw());
    }

    private AuthResponse response(User user) {
        AccessTokenService.IssuedToken access = accessTokens.issue(user);
        return new AuthResponse(access.value(), "Bearer", access.expiresInSeconds(), toResponse(user));
    }

    private UserResponse toResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getPhone(),
                user.getRole(), ownerAccess.ownsAnyVenue(user.getId()), user.getTelegramChatId() != null,
                user.getTelegramChatId() != null ? user.getTelegramUsername() : null, user.getPasswordChangedAt(),
                user.getCreatedAt());
    }

    private User load(long userId) {
        return users.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("UNAUTHENTICATED", "Tài khoản không còn tồn tại"));
    }

    private static Map<String, Object> profileSnapshot(User user) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("displayName", user.getDisplayName());
        m.put("phone", user.getPhone());
        return m;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ApiException emailTaken() {
        return ApiException.conflict("EMAIL_TAKEN", "Email này đã được đăng ký");
    }

    /** Login result: response body plus the refresh token for the cookie. */
    public record Session(AuthResponse body, String refreshToken) {
    }
}
