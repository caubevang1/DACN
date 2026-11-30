package vn.musicbox.shared.exception;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/**
 * Lỗi nghiệp vụ trả về cho client. {@code code} là mã ổn định để frontend xử lý,
 * {@code message} là câu tiếng Việt hiển thị cho người dùng.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final HttpHeaders headers = new HttpHeaders();
    private final Map<String, Object> properties = new LinkedHashMap<>();

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    /** Header gửi kèm phản hồi lỗi, ví dụ Set-Cookie để xóa cookie hỏng. */
    public HttpHeaders headers() {
        return headers;
    }

    public ApiException withHeader(String name, String value) {
        headers.add(name, value);
        return this;
    }

    /** Thuộc tính thêm trong ProblemDetail, ví dụ {@code problems}: danh sách lỗi quy tắc của bảng giá. */
    public Map<String, Object> properties() {
        return properties;
    }

    public ApiException withProperty(String name, Object value) {
        properties.put(name, value);
        return this;
    }

    public static ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }

    public static ApiException unauthorized(String code, String message) {
        return new ApiException(HttpStatus.UNAUTHORIZED, code, message);
    }

    public static ApiException forbidden(String code, String message) {
        return new ApiException(HttpStatus.FORBIDDEN, code, message);
    }

    public static ApiException notFound(String code, String message) {
        return new ApiException(HttpStatus.NOT_FOUND, code, message);
    }

    public static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }
}
