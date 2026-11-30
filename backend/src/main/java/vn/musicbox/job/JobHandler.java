package vn.musicbox.job;

/**
 * Xử lý một loại tác vụ. Gọi mô hình AI hay dịch vụ ngoài phải nằm ngoài transaction;
 * chỉ phần ghi kết quả (đề xuất, sources.result) mới mở transaction ngắn.
 */
public interface JobHandler {

    String type();

    void handle(Job job);
}
