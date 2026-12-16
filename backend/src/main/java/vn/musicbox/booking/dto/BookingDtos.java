package vn.musicbox.booking.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import vn.musicbox.identity.dto.AuthDtos;

public final class BookingDtos {

    private BookingDtos() {
    }

    /** One hour of one room; {@code halves}: state of :00-:30 and :30-:00. */
    public record CellView(String status, List<String> halves, List<Integer> prices) {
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

    /**
     * {@code contactPhone} and {@code customerName}: only to the customer themselves and the venue owner.
     * {@code venuePhone} / {@code venueAddress} are the venue's public details. {@code requestId}: shared by the
     * rooms booked together, null for a booking of its own.
     */
    public record BookingView(long id, long venueId, String venueSlug, String venueName, String venuePhone,
            String venueAddress, long roomId, String roomName,
            String roomType, String kind, OffsetDateTime start, OffsetDateTime end, String status,
            String cancelReason, OffsetDateTime expiresAt, Integer priceTotal, List<PriceLine> priceDetail,
            String customerName, String contactPhone, OffsetDateTime createdAt, String requestId,
            /** group size the customer gave, null for walk-ins and older bookings */
            Integer partySize,
            /** the customer's reason when they cancelled, may be null */
            String cancelNote,
            String venueAvatarUrl,
            /** when the owner marked the customer as arrived */
            OffsetDateTime checkedInAt) {
    }

    public record ScheduleView(AvailabilityView grid, List<BookingView> bookings) {
    }

    /** Customer request: one or more rooms of one venue on one business day, each with its own time. */
    public record BookingForm(
            @NotNull(message = "Vui lòng chọn phòng")
            @Size(min = 1, max = MAX_ROOMS, message = "Mỗi lần đặt từ 1 đến " + MAX_ROOMS + " phòng")
            List<@Valid @NotNull BookingItem> items,
            @Pattern(regexp = AuthDtos.PHONE_REGEX, message = "Số điện thoại không hợp lệ") String contactPhone,
            @Min(value = 1, message = "Số người tối thiểu là 1") @Max(value = 50, message = "Số người tối đa là 50")
            Integer partySize) {
    }

    public static final int MAX_ROOMS = 5;

    /** Customer cancelling; the reason is optional and goes to the venue. */
    public record CancelForm(@Size(max = 200, message = "Lý do tối đa 200 ký tự") String reason) {
    }

    public record BookingItem(
            @NotNull(message = "Vui lòng chọn phòng") Long roomId,
            @NotNull(message = "Vui lòng chọn giờ bắt đầu") OffsetDateTime start,
            @NotNull(message = "Vui lòng chọn thời lượng") @Min(value = 30, message = "Tối thiểu 30 phút")
            @Max(value = 720, message = "Tối đa 12 giờ") Integer minutes) {
    }

    /** Owner entry: WALK_IN (a customer at the counter) or BLOCK (slot closed). */
    public record ManualBookingForm(
            @NotNull(message = "Vui lòng chọn phòng") Long roomId,
            @NotNull(message = "Vui lòng chọn giờ bắt đầu") OffsetDateTime start,
            @NotNull(message = "Vui lòng chọn thời lượng") @Min(value = 30, message = "Tối thiểu 30 phút")
            @Max(value = 1440, message = "Tối đa 24 giờ") Integer minutes,
            @NotNull(message = "Vui lòng chọn loại") @Pattern(regexp = "WALK_IN|BLOCK", message = "Loại không hợp lệ")
            String kind,
            @Pattern(regexp = AuthDtos.PHONE_REGEX, message = "Số điện thoại không hợp lệ") String contactPhone,
            /* walk-ins only: shown as the customer's name on the owner's schedule */
            @Size(max = 100, message = "Tên khách tối đa 100 ký tự") String contactName) {
    }

    public record ExtendForm(
            @NotNull(message = "Vui lòng chọn thời gian gia hạn") @Min(value = 30, message = "Tối thiểu 30 phút")
            @Max(value = 360, message = "Tối đa 6 giờ") Integer minutes) {
    }
}
