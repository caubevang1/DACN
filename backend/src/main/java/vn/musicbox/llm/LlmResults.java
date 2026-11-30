package vn.musicbox.llm;

import java.util.List;

/**
 * Kết quả có cấu trúc mô hình trả về (JSON theo đúng các record này). Cờ dùng Boolean (không dùng boolean)
 * để mô hình bỏ sót một trường thì vẫn đọc được: Jackson 3 mặc định báo lỗi khi null gán vào kiểu nguyên thủy.
 * Ngày giờ để dạng chuỗi (yyyy-MM-dd, HH:mm) rồi mới kiểm tra ở bước sau: mô hình hay viết lệch định dạng.
 */
public final class LlmResults {

    private LlmResults() {
    }

    /** Ảnh bảng giá. */
    public record PriceListResult(Boolean isPriceList, Double confidence, String effectiveFrom,
            List<RoomTypeItem> roomTypes, List<RuleItem> rules, String notes) {
    }

    public record RoomTypeItem(String name, Integer minCapacity, Integer maxCapacity) {
    }

    /** Một ô giá: loại phòng, nhóm ngày (1 = thứ 2 ... 7 = chủ nhật), khung giờ, giá mỗi giờ (đồng). */
    public record RuleItem(String roomType, List<Integer> days, String start, String end, Integer pricePerHour,
            Boolean unitGuessed) {
    }

    /** Bài đăng: phân loại và trích xuất trong một lần gọi. */
    public record PostResult(String category, Double confidence, PriceListResult priceList, List<EventItem> events,
            String reason) {
    }

    /** type: PROMOTION, TEMP_CLOSED, HOURS_CHANGE, OPENING, OTHER. */
    public record EventItem(String type, String title, String conditions, String startDate, String endDate) {
    }

    /** Hai quán có phải một không. */
    public record DuplicateVerdict(Boolean same, Double confidence, String reason) {
    }

    /** Địa chỉ đã chuẩn hóa (ca khó: thiếu số nhà, viết tắt lộn xộn). */
    public record AddressResult(String address, String ward, Double confidence) {
    }
}
