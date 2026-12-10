package vn.musicbox.shared.storage;

import java.util.UUID;

import vn.musicbox.shared.exception.ApiException;

/** Image checks and storage shared by uploads, crawled posts and venue avatars. */
public final class Images {

    public static final int MAX_BYTES = 10 * 1024 * 1024;

    private Images() {
    }

    /** Detects the image type from magic bytes (never trusts the extension or browser Content-Type). */
    public static String type(byte[] b) {
        if (b == null || b.length == 0) {
            throw ApiException.badRequest("IMAGE_EMPTY", "Chưa chọn ảnh");
        }
        if (b.length > MAX_BYTES) {
            throw ApiException.badRequest("IMAGE_TOO_LARGE", "Ảnh lớn hơn 10 MB");
        }
        if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        throw ApiException.badRequest("IMAGE_TYPE", "Chỉ nhận ảnh JPG, PNG hoặc WebP");
    }

    /** Stores an already checked image under {@code <prefix>/<uuid>.<ext>} and returns the key. */
    public static String store(FileStorage storage, String prefix, byte[] bytes, String mime) {
        String ext = switch (mime) {
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> "jpg";
        };
        String key = "%s/%s.%s".formatted(prefix, UUID.randomUUID(), ext);
        storage.put(key, bytes, mime);
        return key;
    }

    /** Checks then stores; null when the bytes are not a supported image (for files from the web). */
    public static String storeIfImage(FileStorage storage, String prefix, byte[] bytes) {
        String mime;
        try {
            mime = type(bytes);
        } catch (ApiException e) {
            return null;
        }
        return store(storage, prefix, bytes, mime);
    }
}
