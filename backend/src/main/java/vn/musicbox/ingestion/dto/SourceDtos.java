package vn.musicbox.ingestion.dto;

import java.time.OffsetDateTime;
import java.util.List;

/** Admin-submitted sources (price images, posts). */
public final class SourceDtos {

    private SourceDtos() {
    }

    public record SourceCreated(long sourceId, long jobId) {
    }

    /** Processing status: latest job of the source and the proposals it produced. */
    public record SourceRow(long id, Long venueId, String venueName, String venueSlug, String kind, String channel,
            String url, boolean hasFile, int fileCount, String preview, OffsetDateTime postedAt, OffsetDateTime collectedAt,
            String result, Long jobId, String jobStatus, Integer jobAttempts, String jobError, long proposals,
            long pendingProposals, Long firstPendingProposalId) {
    }

    public record SourcePage(List<SourceRow> items) {
    }
}
