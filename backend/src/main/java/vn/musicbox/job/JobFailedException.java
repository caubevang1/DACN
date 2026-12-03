package vn.musicbox.job;

/** Job failure. {@code retryable = false} when retrying cannot help (missing data, bad config): the job fails at once. */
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
