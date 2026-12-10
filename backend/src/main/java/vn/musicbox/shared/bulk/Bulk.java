package vn.musicbox.shared.bulk;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.LongConsumer;
import java.util.function.LongFunction;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import vn.musicbox.shared.exception.ApiException;

/**
 * Bulk actions of the admin pages: the single-item action runs once per id, each in its own transaction, so one
 * refused item (already reviewed, venue merged...) is reported and the others still go through.
 */
public final class Bulk {

    public static final int MAX_IDS = 200;
    private static final String IDS_SIZE = "Chọn từ 1 đến " + MAX_IDS + " mục";

    private Bulk() {
    }

    public record BulkIds(@NotNull(message = IDS_SIZE) @Size(min = 1, max = MAX_IDS, message = IDS_SIZE)
            List<@NotNull Long> ids) {
    }

    public record BulkReject(@NotNull(message = IDS_SIZE) @Size(min = 1, max = MAX_IDS, message = IDS_SIZE)
            List<@NotNull Long> ids,
            @NotBlank(message = "Cần ghi lý do") @Size(max = 500) String note) {
    }

    public record BulkStatus(@NotNull(message = IDS_SIZE) @Size(min = 1, max = MAX_IDS, message = IDS_SIZE)
            List<@NotNull Long> ids,
            @NotNull @Pattern(regexp = "ACTIVE|HIDDEN|CLOSED", message = "Trạng thái không hợp lệ") String status) {
    }

    /** Removal requests: DONE applies each request, REJECTED needs a note. */
    public record BulkResolve(@NotNull(message = IDS_SIZE) @Size(min = 1, max = MAX_IDS, message = IDS_SIZE)
            List<@NotNull Long> ids,
            @NotNull @Pattern(regexp = "DONE|REJECTED", message = "Hành động không hợp lệ") String action,
            @Size(max = 1000) String note) {

        @AssertTrue(message = "Cần ghi lý do từ chối")
        public boolean isNoteGiven() {
            return !"REJECTED".equals(action) || (note != null && !note.isBlank());
        }
    }

    /** An item left as it was, with the reason shown to the admin; {@code label} null = the page names it from its rows. */
    public record Skipped(long id, String label, String reason) {
    }

    public record BulkResult(int done, List<Skipped> skipped) {
    }

    public static BulkResult run(Collection<Long> ids, LongConsumer action) {
        return run(ids, id -> null, action);
    }

    /**
     * Runs {@code action} for each id (duplicates once, in the given order). A refused item ({@link ApiException})
     * is skipped with its message; {@code label} names it for the report.
     */
    public static BulkResult run(Collection<Long> ids, LongFunction<String> label, LongConsumer action) {
        int done = 0;
        List<Skipped> skipped = new ArrayList<>();
        for (long id : new LinkedHashSet<>(ids)) {
            try {
                action.accept(id);
                done++;
            } catch (ApiException e) {
                skipped.add(new Skipped(id, labelOf(label, id), e.getMessage()));
            }
        }
        return new BulkResult(done, skipped);
    }

    private static String labelOf(LongFunction<String> label, long id) {
        try {
            String text = label.apply(id);
            return text;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
