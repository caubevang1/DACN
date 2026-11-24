package vn.musicbox.venue.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/** Dữ liệu trả về của phần tra cứu quán. Giá tính bằng đồng/giờ. */
public final class VenueDtos {

    private VenueDtos() {
    }

    /** Một quán trong danh sách kết quả tìm kiếm. */
    public record VenueSummary(
            long id,
            String slug,
            String name,
            String address,
            String ward,
            Double lat,
            Double lng,
            /** Khoảng cách tới điểm tìm (mét), null nếu không tìm theo vị trí */
            Integer distanceM,
            ChainRef chain,
            /** Giá thấp/cao nhất trong các khung giá khớp bộ lọc; null nếu quán chưa có bảng giá */
            Integer priceFrom,
            Integer priceTo,
            LocalDate priceConfirmedAt,
            boolean openNow,
            boolean hasActiveEvent) {
    }

    public record VenuePage(List<VenueSummary> items, long total, int page, int size) {
    }

    public record ChainRef(String slug, String name) {
    }

    public record WardCount(String ward, long venues) {
    }

    /** Quán đã gộp vào quán khác: frontend chuyển hướng sang {@code redirectTo}. */
    public record MergedVenue(String status, String redirectTo) {
    }

    public record VenueDetail(
            long id,
            String slug,
            String name,
            /** ACTIVE hoặc CLOSED (quán đã ngừng hoạt động vẫn xem được qua đường dẫn cũ) */
            String status,
            String address,
            String ward,
            Double lat,
            Double lng,
            String phone,
            ChainRef chain,
            String fanpageUrl,
            int minBookingMinutes,
            boolean openNow,
            List<OpeningHour> openingHours,
            List<RoomTypeView> roomTypes,
            PriceListView priceList,
            List<EventView> events) {
    }

    /** weekday: 1 = thứ 2 ... 7 = chủ nhật; close <= open nghĩa là qua đêm, 00:00 - 00:00 là mở 24 giờ. */
    public record OpeningHour(int weekday, LocalTime open, LocalTime close, boolean overnight) {
    }

    public record RoomTypeView(long id, String name, int minCapacity, int maxCapacity) {
    }

    public record PriceListView(
            long id,
            /** AI, OWNER, OWNER_CONFIRMED, ADMIN */
            String origin,
            LocalDate effectiveFrom,
            LocalDate confirmedAt,
            /** Xác nhận đã quá 90 ngày: hiện nhãn "có thể đã thay đổi" */
            boolean stale,
            SourceView source,
            List<PriceGroup> groups) {
    }

    public record SourceView(String kind, String url, OffsetDateTime postedAt, OffsetDateTime collectedAt) {
    }

    /** Các khung giá của một loại phòng. */
    public record PriceGroup(long roomTypeId, String roomType, int minCapacity, int maxCapacity, List<PriceRuleView> rules) {
    }

    /** end <= start nghĩa là qua nửa đêm. */
    public record PriceRuleView(List<Integer> days, LocalTime start, LocalTime end, int pricePerHour,
            boolean unitGuessed) {
    }

    public record EventView(long id, String type, String title, String conditions, LocalDate startDate,
            LocalDate endDate, boolean endGuessed, String sourceUrl) {
    }

    public record ChainDetail(String slug, String name, List<VenueSummary> venues) {
    }
}
