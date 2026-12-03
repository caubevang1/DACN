package vn.musicbox.shared.exception;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/** Business error returned to the client: {@code code} is stable for the frontend, {@code message} is Vietnamese text for users. */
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

    /** Extra response headers, e.g. Set-Cookie to clear a bad cookie. */
    public HttpHeaders headers() {
        return headers;
    }

    public ApiException withHeader(String name, String value) {
        headers.add(name, value);
        return this;
    }

    /** Extra ProblemDetail properties, e.g. {@code problems}: price rule violations. */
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
