package vn.musicbox.booking.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import vn.musicbox.identity.dto.AuthDtos;

public final class BookingDtos {

    private BookingDtos() {
    }

    /** One hour of one room; {@code halves}: state of :00-:30 and :30-:00. */
    public record CellView(String status, List<String> halves, Integer pricePerHour) {
    }

    public record RoomRowView(long id, String name, long roomTypeId, String roomType, int minCapacity, int maxCapacity,
            List<CellView> cells) {
    }

    /**
     * Grid of one business day. {@code columns}: start of each hour column. {@code bookable} false comes with
     * {@code reason} (no owner, no price list, no room).
     */
    public record AvailabilityView(long venueId, String venueSlug, String venueName, LocalDate date, boolean open,
            boolean bookable, String reason, int minBookingMinutes, List<OffsetDateTime> columns,
            List<RoomRowView> rooms) {
    }

    /** One price_detail line, local times "HH:mm". */
    public record PriceLine(String from, String to, int pricePerHour, int amount) {
    }

    public record QuoteView(int total, List<PriceLine> lines) {
    }

    /** {@code contactPhone} and {@code customerName}: only to the customer themselves and the venue owner. */
    public record BookingView(long id, long venueId, String venueSlug, String venueName, long roomId, String roomName,
            String roomType, String kind, OffsetDateTime start, OffsetDateTime end, String status,
            String cancelReason, OffsetDateTime expiresAt, Integer priceTotal, List<PriceLine> priceDetail,
            String customerName, String contactPhone, OffsetDateTime createdAt) {
    }

    public record ScheduleView(AvailabilityView grid, List<BookingView> bookings) {
    }

    public record BookingForm(
            @NotNull(message = "Vui lòng chọn phòng") Long roomId,
            @NotNull(message = "Vui lòng chọn giờ bắt đầu") OffsetDateTime start,
            @NotNull(message = "Vui lòng chọn thời lượng") @Min(value = 30, message = "Tối thiểu 30 phút")
            @Max(value = 720, message = "Tối đa 12 giờ") Integer minutes,
            @Pattern(regexp = AuthDtos.PHONE_REGEX, message = "Số điện thoại không hợp lệ") String contactPhone) {
    }

    /** Owner entry: WALK_IN (a customer at the counter) or BLOCK (slot closed). */
    public record ManualBookingForm(
            @NotNull(message = "Vui lòng chọn phòng") Long roomId,
            @NotNull(message = "Vui lòng chọn giờ bắt đầu") OffsetDateTime start,
            @NotNull(message = "Vui lòng chọn thời lượng") @Min(value = 30, message = "Tối thiểu 30 phút")
            @Max(value = 1440, message = "Tối đa 24 giờ") Integer minutes,
            @NotNull(message = "Vui lòng chọn loại") @Pattern(regexp = "WALK_IN|BLOCK", message = "Loại không hợp lệ")
            String kind,
            @Pattern(regexp = AuthDtos.PHONE_REGEX, message = "Số điện thoại không hợp lệ") String contactPhone) {
    }

    public record ExtendForm(
            @NotNull(message = "Vui lòng chọn thời gian gia hạn") @Min(value = 30, message = "Tối thiểu 30 phút")
            @Max(value = 360, message = "Tối đa 6 giờ") Integer minutes) {
    }
}
