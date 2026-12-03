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

    /** Admin queue row (claims and removal requests share it; {@code scope}/{@code reason} only for removals). */
    public record RequestRow(long id, long venueId, String venueName, String venueSlug, String venueStatus,
            String currentOwnerEmail, long userId, String userEmail, String userName, String userPhone,
            boolean requesterIsOwner, String scope, String message, boolean hasEvidence, String status,
            String reviewNote, String reviewerEmail, OffsetDateTime createdAt, OffsetDateTime reviewedAt) {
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

    public record OpeningHoursForm(@NotNull Integer venueVersion,
            @NotNull @Size(max = 28) List<@Valid @NotNull OpeningHourForm> hours) {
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

    public record RoomsForm(@NotNull Integer venueVersion,
            @NotNull @Size(max = 30) List<@Valid @NotNull RoomTypeForm> roomTypes,
            @NotNull @Size(max = 100) List<@Valid @NotNull RoomForm> rooms) {
    }

    public record RoomTypeView(long id, String name, int minCapacity, int maxCapacity, boolean inUse) {
    }

    public record RoomView(long id, String name, String roomType, boolean active, boolean hasBookings) {
    }

    public record HourView(int weekday, String open, String close) {
    }

    /** Everything the portal edits except basic info (which uses the admin venue form). */
    public record OwnerVenueData(long id, String slug, String name, int dataVersion, List<HourView> openingHours,
            List<RoomTypeView> roomTypes, List<RoomView> rooms, PriceDraft priceList, String priceOrigin,
            LocalDate priceConfirmedAt, long awaitingConfirmation) {
    }

    public record PriceListForm(@NotNull Integer venueVersion, @NotNull PriceDraft draft) {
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
            List<String> problems) {
    }

    /** Price lists: one decision per line. Events: {@code event} is the (possibly edited) event to publish. */
    public record ConfirmRequest(@NotNull Integer venueVersion, List<Decision> decisions, EventDraft event) {
    }

    public record ConfirmResult(long id, String status, int accepted, int total) {
    }
}
