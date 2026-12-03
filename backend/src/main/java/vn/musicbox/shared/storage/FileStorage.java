package vn.musicbox.shared.storage;

/** File store (price images, post images, ownership documents). S3 in production, in-memory in tests. Keys look like {@code sources/2026/12/<uuid>.jpg}. */
public interface FileStorage {

    void put(String key, byte[] bytes, String contentType);

    /** @throws StoredFileNotFoundException when the file does not exist */
    StoredFile get(String key);

    void delete(String key);

    record StoredFile(byte[] bytes, String contentType) {
    }

    class StoredFileNotFoundException extends RuntimeException {
        public StoredFileNotFoundException(String key) {
            super("Không tìm thấy tệp " + key);
        }
    }
}
