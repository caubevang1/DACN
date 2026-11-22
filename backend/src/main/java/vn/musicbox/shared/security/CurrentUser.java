package vn.musicbox.shared.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import vn.musicbox.shared.exception.ApiException;

/** Lấy mã người dùng đang đăng nhập từ access token (claim {@code sub}). */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static long id() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
            return Long.parseLong(jwt.getSubject());
        }
        throw ApiException.unauthorized("UNAUTHENTICATED", "Bạn cần đăng nhập để thực hiện thao tác này");
    }
}
