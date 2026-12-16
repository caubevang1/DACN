package vn.musicbox.owner.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;
import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.pricing.service.PriceDiff.Decision;
import vn.musicbox.pricing.service.PriceDiff.Line;
import vn.musicbox.review.dto.ProposalDtos.SourceBrief;
import vn.musicbox.review.service.OfficialWriter.EventDraft;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueForm;
import vn.musicbox.venue.dto.HourRange;

/** Owner claims, removal requests and the owner portal. */
public final class OwnerDtos {

    private OwnerDtos() {
    }

    static final String HHMM = "^([01][0-9]|2[0-3]):[0-5][0-9]$";

    // ------------------------------------------------------------ claims and removal requests

    /** A user's own claim or removal request. {@code scope} is null for claims. */
    public record MyRequest(long id, long venueId, String venueName, String venueSlug, String scope, String status,
            String reviewNote, OffsetDateTime createdAt, OffsetDateTime reviewedAt) {
    }

    /**
     * Admin queue row (claims and removal requests share it; {@code scope} only for removals, {@code role} only for
     * claims). {@code userVenues}: venues the requester already owns; {@code evidenceCount}: files attached.
     */
    public record RequestRow(long id, long venueId, String venueName, String venueSlug, String venueStatus,
            String currentOwnerEmail, long userId, String userEmail, String userName, String userPhone,
            long userVenues, boolean requesterIsOwner, String scope, String message, String role, int evidenceCount,
            String status, String reviewNote, String reviewerEmail, OffsetDateTime createdAt, OffsetDateTime reviewedAt) {
    }

    public record RequestPage(List<RequestRow> items, long pending) {
    }

    public record RejectRequest(@NotBlank(message = "Cần ghi lý do") @Size(max = 1000) String note) {
    }

    public record ResolveRequest(
            @NotNull @Pattern(regexp = "DONE|REJECTED", message = "Hành động không hợp lệ") String action,
            @Size(max = 1000) String note) {
    }

    public record Created(long id) {
    }

    // ------------------------------------------------------------ owner portal

    public record OpeningHourForm(
            @NotNull @Min(1) @Max(7) Integer weekday,
            @NotNull @Pattern(regexp = HHMM, message = "Giờ phải có dạng HH:mm") String open,
            @NotNull @Pattern(regexp = HHMM, message = "Giờ phải có dạng HH:mm") String close) {
    }

    public record RoomTypeForm(Long id,
            @NotBlank(message = "Loại phòng cần tên") @Size(max = 100) String name,
            @NotNull @Min(1) @Max(50) Integer minCapacity,
            @NotNull @Min(1) @Max(50) Integer maxCapacity) {
    }

    public record RoomForm(Long id,
            @NotBlank(message = "Phòng cần tên") @Size(max = 100) String name,
            @NotBlank(message = "Phòng cần loại phòng") String roomType,
            boolean active) {
    }

    public record RoomsPart(@NotNull @Size(max = 30) List<@Valid @NotNull RoomTypeForm> roomTypes,
            @NotNull @Size(max = 100) List<@Valid @NotNull RoomForm> rooms) {
    }

    /**
     * The listing editor's one save: every part is optional (null = unchanged) and all of them are written in one
     * transaction after one version check. {@code info.dataVersion} is ignored.
     */
    public record ListingForm(@NotNull Integer venueVersion, @Valid VenueForm info, Boolean onlineBooking,
            @Size(max = 28) List<@Valid @NotNull OpeningHourForm> hours, @Valid RoomsPart rooms,
            PriceDraft priceList) {
    }

    public record RoomTypeView(long id, String name, int minCapacity, int maxCapacity, boolean inUse) {
    }

    public record RoomView(long id, String name, String roomType, boolean active, boolean hasBookings) {
    }

    /** Everything the portal edits except basic info (which uses the admin venue form). */
    public record OwnerVenueData(long id, String slug, String name, int dataVersion, boolean onlineBooking,
            List<HourRange> openingHours,
            List<RoomTypeView> roomTypes, List<RoomView> rooms, PriceDraft priceList, String priceOrigin,
            LocalDate priceConfirmedAt, List<LocalDate> scheduledPriceDates, long awaitingConfirmation) {
    }

    // ------------------------------------------------------------ owner confirmation

    public record AwaitingRow(long id, String type, String summary, Long sourceId, OffsetDateTime createdAt,
            OffsetDateTime escalatesAt) {
    }

    /**
     * Comparison recomputed against current data on every read. {@code stale}: the venue changed since
     * the post was compared ({@code base_version}), so these lines are the new comparison.
     */
    public record ConfirmDetail(long id, String type, String status, long venueId, String venueName, int venueVersion,
            boolean stale, OffsetDateTime createdAt, OffsetDateTime escalatesAt, SourceBrief source,
            List<Line> lines, PriceDraft currentPrice, PriceDraft proposedPrice, JsonNode event,
            List<HourRange> currentHours, List<HourRange> proposedHours, List<String> problems) {
    }

    /**
     * Price lists: one decision per line. Events: {@code event} is the (possibly edited) event to publish.
     * Opening hours: the proposed week is applied as a whole.
     */
    public record ConfirmRequest(@NotNull Integer venueVersion, List<Decision> decisions, EventDraft event) {
    }

    public record ConfirmResult(long id, String status, int accepted, int total) {
    }

    /**
     * A venue on the owner home page. {@code awaiting}: changes from the owner's posts waiting for confirmation;
     * {@code todayBookings}: online and walk-in bookings starting today; {@code pendingBookings}: online bookings
     * waiting for the venue to confirm.
     */
    public record OwnedVenue(long id, String name, String slug, String status, String address, long awaiting,
            long todayBookings, long pendingBookings, long activeRooms, long totalRooms, String avatarUrl) {
    }
}
