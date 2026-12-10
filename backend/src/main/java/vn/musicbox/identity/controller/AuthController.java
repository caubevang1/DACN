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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import vn.musicbox.identity.dto.AuthDtos.AuthResponse;
import vn.musicbox.identity.dto.AuthDtos.ChangePasswordRequest;
import vn.musicbox.identity.dto.AuthDtos.ForgotPasswordRequest;
import vn.musicbox.identity.dto.AuthDtos.LoginRequest;
import vn.musicbox.identity.dto.AuthDtos.RegisterRequest;
import vn.musicbox.identity.dto.AuthDtos.ResetPasswordRequest;
import vn.musicbox.identity.service.AccountService;
import vn.musicbox.identity.service.AccountService.Session;
import vn.musicbox.identity.service.PasswordResetService;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.security.ClientIp;
import vn.musicbox.shared.security.CurrentUser;

/** Register, login, token refresh, logout. Access token in the body; refresh token in an HttpOnly cookie ({@value RefreshCookie#NAME}). */
@RestController
@RequestMapping("/api/auth")
@Profile("api")
public class AuthController {

    private final AccountService accounts;
    private final PasswordResetService passwordResets;
    private final RefreshCookie cookie;

    public AuthController(AccountService accounts, PasswordResetService passwordResets, RefreshCookie cookie) {
        this.accounts = accounts;
        this.passwordResets = passwordResets;
        this.cookie = cookie;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest req,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String device) {
        return withCookie(HttpStatus.CREATED, accounts.register(req, device));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest req,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String device,
            HttpServletRequest request) {
        return withCookie(HttpStatus.OK, accounts.login(req, device, ClientIp.of(request)));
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
            // Bad or revoked token: clear the cookie, unless another tab just rotated it
            if ("REFRESH_TOKEN_ROTATED".equals(e.code())) {
                throw e;
            }
            throw e.withHeader(RefreshCookie.headerName(), cookie.clear());
        }
    }

    /** Change password. Lives under /api/auth to receive the refresh cookie: keeps this session, revokes all others. */
    @PostMapping("/password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest req,
            @CookieValue(value = RefreshCookie.NAME, required = false) String refreshToken) {
        accounts.changePassword(CurrentUser.id(), req, refreshToken);
        return ResponseEntity.noContent().build();
    }

    /** Emails a reset link when the address is registered; always 204 so the answer reveals nothing. */
    @PostMapping("/password/forgot")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest req) {
        passwordResets.requestLink(req.email());
        return ResponseEntity.noContent().build();
    }

    /** New password from the emailed link; every device is signed out. */
    @PostMapping("/password/reset")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest req) {
        passwordResets.reset(req);
        return ResponseEntity.noContent().header(RefreshCookie.headerName(), cookie.clear()).build();
    }

    /** Signs out every device, this one included. */
    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutEverywhere() {
        accounts.logoutEverywhere(CurrentUser.id());
        return ResponseEntity.noContent().header(RefreshCookie.headerName(), cookie.clear()).build();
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
