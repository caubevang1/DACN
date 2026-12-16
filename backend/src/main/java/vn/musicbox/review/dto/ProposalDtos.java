package vn.musicbox.review.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/** Proposal review queue types. */
public final class ProposalDtos {

    private ProposalDtos() {
    }

    public record ProposalRow(long id, String type, String status, Double confidence, long venueId, String venueName,
            String venueSlug, Long sourceId, String sourceKind, String model, String summary, int warnings,
            OffsetDateTime createdAt, OffsetDateTime reviewedAt) {
    }

    /** {@code pending}: pending count per type. */
    public record ProposalPage(List<ProposalRow> items, long total, int page, int size, Map<String, Long> pending) {
    }

    /**
     * What "approve all" would do now: {@code approvable} proposals go through, {@code lowConfidence} of them have a
     * confidence below {@code threshold} (or none), {@code heldBack} stay pending.
     */
    public record ApproveAllPreview(int approvable, int lowConfidence, int heldBack, double threshold,
            List<ApprovalItem> items, boolean more) {
    }

    public record ApprovalItem(long id, @NotBlank @Size(max = 64) String fingerprint) {
    }

    public record ApproveBatch(@NotNull @Size(min = 1, max = 500) List<@NotNull @Valid ApprovalItem> items) {
    }

    public record VenueBrief(long id, String slug, String name, String address, String ward, Double lat, Double lng,
            String phone, String status, int dataVersion, String fanpageUrl, String ownerEmail) {
    }

    /** {@code officialFanpage}: the source is a post on the venue's official fanpage. */
    public record SourceBrief(long id, String kind, String channel, String url, String contentText,
            OffsetDateTime postedAt, OffsetDateTime collectedAt, boolean hasFile, boolean officialFanpage) {
    }

    /**
     * Proposal plus current data for comparison. {@code current} matches {@code content} (PRICE_LIST, ADDRESS),
     * or is {@code {"events": [...]}} (EVENT) / {@code {"keep": ..., "merge": ...}} (MERGE).
     * {@code guard}: why the 30-day rule would reject it; {@code stale}: venue changed since the proposal was made.
     */
    /** {@code jobId}: the worker job that produced the proposal (null for proposals made by hand). */
    public record ProposalDetail(long id, String type, String status, Double confidence, String model,
            String promptVersion, Long jobId, Integer baseVersion, OffsetDateTime createdAt, String reviewNote,
            String reviewerEmail, OffsetDateTime reviewedAt, VenueBrief venue, SourceBrief source, JsonNode content,
            JsonNode current, List<String> problems, String guard, boolean stale) {
    }

    /** {@code venueVersion}: venue data_version the admin compared against (prevents overwriting newer edits). {@code content}: edited content; omit to approve as is. */
    public record ApproveRequest(@NotNull(message = "Thiếu phiên bản dữ liệu quán") Integer venueVersion,
            JsonNode content) {
    }

    public record RejectRequest(@NotBlank(message = "Cần ghi lý do từ chối") @Size(max = 500) String note) {
    }

    /** {@code createdId}: new price list or event (null for ADDRESS, MERGE). */
    public record ReviewResult(long id, String status, Long createdId) {
    }
}
