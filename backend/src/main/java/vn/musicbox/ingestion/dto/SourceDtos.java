package vn.musicbox.ingestion.dto;

import java.time.OffsetDateTime;
import java.util.List;

/** Nguồn dữ liệu do quản trị viên đưa vào (ảnh bảng giá, bài đăng). */
public final class SourceDtos {

    private SourceDtos() {
    }

    public record SourceCreated(long sourceId, long jobId) {
    }

    /** Trạng thái xử lý: job gần nhất của nguồn và số đề xuất sinh ra. */
    public record SourceRow(long id, Long venueId, String venueName, String venueSlug, String kind, String channel,
            String url, boolean hasFile, String preview, OffsetDateTime postedAt, OffsetDateTime collectedAt,
            String result, Long jobId, String jobStatus, Integer jobAttempts, String jobError, long proposals,
            long pendingProposals, Long firstPendingProposalId) {
    }

    public record SourcePage(List<SourceRow> items) {
    }
}
