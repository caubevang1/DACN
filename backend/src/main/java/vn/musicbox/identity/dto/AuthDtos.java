package vn.musicbox.identity.dto;

import java.time.OffsetDateTime;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request/response types of the account module. */
public final class AuthDtos {

    private AuthDtos() {
    }

    /** Vietnamese mobile number: 0xxxxxxxxx or +84xxxxxxxxx (optional). */
    public static final String PHONE_REGEX = "^(0|\\+84)[0-9]{9}$";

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

    public record ForgotPasswordRequest(
            @NotBlank(message = "Vui lòng nhập email")
            @Email(message = "Email không hợp lệ")
            @Size(max = 254, message = "Email quá dài")
            String email) {
    }

    public record ResetPasswordRequest(
            @NotBlank(message = "Liên kết đặt lại mật khẩu không hợp lệ")
            @Size(max = 100, message = "Liên kết đặt lại mật khẩu không hợp lệ")
            String token,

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
            /** Telegram @username of the linked chat, when Telegram sent one */
            String telegramUsername,
            /** null until the password is first changed or reset */
            OffsetDateTime passwordChangedAt,
            OffsetDateTime createdAt) {
    }

    /** Access token in the body; the refresh token only travels in the HttpOnly cookie. */
    public record AuthResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) {
    }
}
