package vn.musicbox.job;

/**
 * Tác vụ thất bại. {@code retryable = false} khi chạy lại cũng vô ích (thiếu dữ liệu, sai cấu hình):
 * tác vụ chuyển FAILED ngay thay vì thử lại.
 */
public class JobFailedException extends RuntimeException {

    private final boolean retryable;

    private JobFailedException(String message, Throwable cause, boolean retryable) {
        super(message, cause);
        this.retryable = retryable;
    }

    public static JobFailedException permanent(String message) {
        return new JobFailedException(message, null, false);
    }

    public static JobFailedException retryable(String message, Throwable cause) {
        return new JobFailedException(message, cause, true);
    }

    public boolean retryable() {
        return retryable;
    }
}
