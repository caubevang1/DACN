package vn.musicbox.identity.dto;

import java.time.OffsetDateTime;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Dữ liệu vào/ra của module tài khoản. */
public final class AuthDtos {

    private AuthDtos() {
    }

    /** Số di động Việt Nam: 0xxxxxxxxx hoặc +84xxxxxxxxx (không bắt buộc). */
    static final String PHONE_REGEX = "^(0|\\+84)[0-9]{9}$";

    public record RegisterRequest(
            @NotBlank(message = "Vui lòng nhập email")
            @Email(message = "Email không hợp lệ")
            @Size(max = 254, message = "Email quá dài")
            String email,

            @NotBlank(message = "Vui lòng nhập mật khẩu")
            @Size(min = 8, max = 72, message = "Mật khẩu dài từ 8 đến 72 ký tự")
            String password,

            @NotBlank(message = "Vui lòng nhập tên hiển thị")
            @Size(max = 100, message = "Tên hiển thị tối đa 100 ký tự")
            String displayName,

            @Pattern(regexp = PHONE_REGEX, message = "Số điện thoại không hợp lệ")
            String phone) {
    }

    public record LoginRequest(
            @NotBlank(message = "Vui lòng nhập email") String email,
            @NotBlank(message = "Vui lòng nhập mật khẩu") String password) {
    }

    public record UpdateProfileRequest(
            @NotBlank(message = "Vui lòng nhập tên hiển thị")
            @Size(max = 100, message = "Tên hiển thị tối đa 100 ký tự")
            String displayName,

            @Pattern(regexp = PHONE_REGEX, message = "Số điện thoại không hợp lệ")
            String phone) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "Vui lòng nhập mật khẩu hiện tại") String currentPassword,

            @NotBlank(message = "Vui lòng nhập mật khẩu mới")
            @Size(min = 8, max = 72, message = "Mật khẩu dài từ 8 đến 72 ký tự")
            String newPassword) {
    }

    public record UserResponse(
            long id,
            String email,
            String displayName,
            String phone,
            String role,
            boolean owner,
            boolean telegramLinked,
            OffsetDateTime createdAt) {
    }

    /** Access token trả trong body; refresh token chỉ nằm trong cookie HttpOnly. */
    public record AuthResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) {
    }
}
