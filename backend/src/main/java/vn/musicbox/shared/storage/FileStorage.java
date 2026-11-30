package vn.musicbox.shared.storage;

/**
 * Kho tệp (ảnh bảng giá, ảnh bài đăng, giấy tờ xác minh). Bản thật là S3; test thay bằng bản trong bộ nhớ.
 * Khóa tệp do nơi gọi đặt, ví dụ {@code sources/2026/12/<uuid>.jpg}.
 */
public interface FileStorage {

    void put(String key, byte[] bytes, String contentType);

    /** @throws StoredFileNotFoundException khi không có tệp */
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
