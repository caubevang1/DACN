package vn.musicbox.review.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/** Hàng đợi duyệt đề xuất. */
public final class ProposalDtos {

    private ProposalDtos() {
    }

    public record ProposalRow(long id, String type, String status, Double confidence, long venueId, String venueName,
            String venueSlug, Long sourceId, String sourceKind, String model, String summary, int warnings,
            OffsetDateTime createdAt, OffsetDateTime reviewedAt) {
    }

    /** {@code pending}: số đề xuất chờ duyệt theo loại. */
    public record ProposalPage(List<ProposalRow> items, long total, int page, int size, Map<String, Long> pending) {
    }

    public record VenueBrief(long id, String slug, String name, String address, String ward, Double lat, Double lng,
            String phone, String status, int dataVersion, String fanpageUrl, String ownerEmail) {
    }

    /** {@code officialFanpage}: nguồn là bài trên fanpage chính thức của quán. */
    public record SourceBrief(long id, String kind, String channel, String url, String contentText,
            OffsetDateTime postedAt, OffsetDateTime collectedAt, boolean hasFile, boolean officialFanpage) {
    }

    /**
     * Đề xuất kèm dữ liệu hiện tại để so sánh. {@code current} cùng dạng với {@code content} (PRICE_LIST, ADDRESS),
     * {@code {"events": [...]}} (EVENT) hoặc {@code {"keep": ..., "merge": ...}} (MERGE).
     * {@code guard}: lý do quy tắc 30 ngày sẽ từ chối nếu duyệt; {@code stale}: dữ liệu quán đã đổi sau khi tạo đề xuất.
     */
    public record ProposalDetail(long id, String type, String status, Double confidence, String model,
            String promptVersion, Integer baseVersion, OffsetDateTime createdAt, String reviewNote,
            String reviewerEmail, OffsetDateTime reviewedAt, VenueBrief venue, SourceBrief source, JsonNode content,
            JsonNode current, List<String> problems, String guard, boolean stale) {
    }

    /**
     * {@code venueVersion}: data_version của quán mà quản trị viên đã xem khi so sánh (chống ghi đè thay đổi mới hơn).
     * {@code content}: nội dung đã sửa; bỏ trống là duyệt nguyên đề xuất.
     */
    public record ApproveRequest(@NotNull(message = "Thiếu phiên bản dữ liệu quán") Integer venueVersion,
            JsonNode content) {
    }

    public record RejectRequest(@NotBlank(message = "Cần ghi lý do từ chối") @Size(max = 500) String note) {
    }

    /** {@code createdId}: bảng giá, sự kiện vừa tạo (null với ADDRESS, MERGE). */
    public record ReviewResult(long id, String status, Long createdId) {
    }
}
