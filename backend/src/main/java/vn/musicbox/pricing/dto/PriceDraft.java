package vn.musicbox.pricing.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Bảng giá dạng nháp: nội dung đề xuất PRICE_LIST ({@code proposals.content}) và bản quản trị viên sửa trước khi duyệt.
 * Giờ dạng "HH:mm"; ngày 1 = thứ 2 ... 7 = chủ nhật; giá theo giờ, đơn vị đồng.
 * {@code warnings}: các lỗi quy tắc phát hiện được lúc tạo đề xuất (không gửi lên khi duyệt).
 */
public record PriceDraft(LocalDate effectiveFrom, List<RoomTypeDraft> roomTypes, List<RuleDraft> rules, String notes,
        List<String> warnings) {

    public PriceDraft {
        roomTypes = roomTypes == null ? List.of() : roomTypes;
        rules = rules == null ? List.of() : rules;
        warnings = warnings == null ? List.of() : warnings;
    }

    public PriceDraft withWarnings(List<String> newWarnings) {
        return new PriceDraft(effectiveFrom, roomTypes, rules, notes, newWarnings);
    }

    public record RoomTypeDraft(String name, Integer minCapacity, Integer maxCapacity) {
    }

    /** {@code unitGuessed}: ảnh chỉ ghi "30" không có đơn vị (bỏ trống là false). */
    public record RuleDraft(String roomType, List<Integer> days, String start, String end, Integer pricePerHour,
            Boolean unitGuessed) {

        public RuleDraft {
            unitGuessed = Boolean.TRUE.equals(unitGuessed);
        }
    }
}
