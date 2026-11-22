package vn.musicbox.identity.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import vn.musicbox.identity.dto.AuthDtos.AuthResponse;
import vn.musicbox.identity.dto.AuthDtos.ChangePasswordRequest;
import vn.musicbox.identity.dto.AuthDtos.LoginRequest;
import vn.musicbox.identity.dto.AuthDtos.RegisterRequest;
import vn.musicbox.identity.service.AccountService;
import vn.musicbox.identity.service.AccountService.Session;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.security.CurrentUser;

/**
 * Đăng ký, đăng nhập, làm mới token, đăng xuất.
 * Access token trả trong body; refresh token đặt trong cookie HttpOnly {@value RefreshCookie#NAME}.
 */
@RestController
@RequestMapping("/api/auth")
@Profile("api")
public class AuthController {

    private final AccountService accounts;
    private final RefreshCookie cookie;

    public AuthController(AccountService accounts, RefreshCookie cookie) {
        this.accounts = accounts;
        this.cookie = cookie;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest req,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String device) {
        return withCookie(HttpStatus.CREATED, accounts.register(req, device));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest req,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String device) {
        return withCookie(HttpStatus.OK, accounts.login(req, device));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            @CookieValue(value = RefreshCookie.NAME, required = false) String refreshToken,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String device) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw ApiException.unauthorized("REFRESH_TOKEN_MISSING", "Bạn chưa đăng nhập");
        }
        try {
            return withCookie(HttpStatus.OK, accounts.refresh(refreshToken, device));
        } catch (ApiException e) {
            // token hỏng hoặc bị thu hồi: xóa cookie để trình duyệt không gửi lại;
            // riêng trường hợp tab khác vừa làm mới thì giữ cookie mới của tab đó
            if ("REFRESH_TOKEN_ROTATED".equals(e.code())) {
                throw e;
            }
            throw e.withHeader(RefreshCookie.headerName(), cookie.clear());
        }
    }

    /**
     * Đổi mật khẩu (cần access token). Đặt dưới /api/auth để nhận được cookie refresh:
     * giữ phiên hiện tại, thu hồi mọi phiên trên thiết bị khác.
     */
    @PostMapping("/password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest req,
            @CookieValue(value = RefreshCookie.NAME, required = false) String refreshToken) {
        accounts.changePassword(CurrentUser.id(), req, refreshToken);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CookieValue(value = RefreshCookie.NAME, required = false) String refreshToken) {
        accounts.logout(refreshToken);
        return ResponseEntity.noContent().header(RefreshCookie.headerName(), cookie.clear()).build();
    }

    private ResponseEntity<AuthResponse> withCookie(HttpStatus status, Session session) {
        return ResponseEntity.status(status)
                .header(RefreshCookie.headerName(), cookie.set(session.refreshToken()))
                .body(session.body());
    }
}
