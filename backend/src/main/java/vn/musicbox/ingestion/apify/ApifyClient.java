package vn.musicbox.ingestion.apify;

import java.time.OffsetDateTime;
import java.util.List;

/** Collects public posts of a Facebook page (no comments). Production: Apify actor; tests: a fake. */
public interface ApifyClient {

    boolean configured();

    /** Posts of the page newer than {@code since}, newest first, at most {@code limit}. */
    List<Post> posts(String pageUrl, OffsetDateTime since, int limit);

    /** Profile picture URL of the page (CDN, about 200x200, short-lived), null when it has none. */
    String pageAvatarUrl(String pageUrl);

    /** Image bytes of a post (CDN URL from {@link Post#imageUrls()}), at most {@code maxBytes}; null if not readable. */
    byte[] download(String url, int maxBytes);

    record Post(String id, String url, String text, OffsetDateTime postedAt, List<String> imageUrls) {
    }

    /** Failure calling the provider; retryable = worth trying later (timeout, 5xx, rate limit). */
    class ApifyException extends RuntimeException {

        private final boolean retryable;

        public ApifyException(String message, boolean retryable) {
            super(message);
            this.retryable = retryable;
        }

        public boolean retryable() {
            return retryable;
        }
    }
}
