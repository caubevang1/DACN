package vn.musicbox.ingestion.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import vn.musicbox.ingestion.dto.SourceDtos.SourceCreated;
import vn.musicbox.ingestion.dto.SourceDtos.SourcePage;
import vn.musicbox.ingestion.dto.SourceDtos.SourceRow;
import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobTypes;
import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.storage.FileStorage;
import vn.musicbox.shared.storage.FileStorage.StoredFile;
import vn.musicbox.shared.storage.FileStorage.StoredFileNotFoundException;

/**
 * Source intake from admins (price images, pasted posts) and owners (the "send a new post" screen).
 * The file goes to S3 first; the {@code sources} row and its job are created in one transaction,
 * and the file is deleted if that transaction fails.
 */
@Service
public class SourceAdminService {

    public static final int MAX_IMAGE_BYTES = 10 * 1024 * 1024;
    public static final int MAX_POST_CHARS = 20_000;
    public static final String ADMIN_CHANNEL = "ADMIN_UPLOAD";
    public static final String OWNER_CHANNEL = "OWNER_SUBMIT";
    private static final Pattern HTTPS_URL = Pattern.compile("^https://\\S+$");

    private final JdbcClient jdbc;
    private final FileStorage storage;
    private final JobQueue jobs;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    public SourceAdminService(JdbcClient jdbc, FileStorage storage, JobQueue jobs, AuditService audit,
            TransactionTemplate tx, Clock clock) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.jobs = jobs;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
    }

    /** Price image: IMAGE source + extract_price job. */
    public SourceCreated uploadImage(long actorId, long venueId, byte[] image, String url, LocalDate postedOn) {
        checkVenue(venueId);
        String mime = imageType(image);
        String checkedUrl = checkUrl(url);
        String key = store(image, mime);
        return inTransactionOrDelete(key, () -> create(actorId, venueId, "IMAGE", ADMIN_CHANNEL, checkedUrl, key, null,
                postedOn, JobTypes.EXTRACT_PRICE));
    }

    /** Post (text, optionally one image): POST source + read_post job. */
    public SourceCreated createPost(long actorId, long venueId, String text, byte[] image, String url,
            LocalDate postedOn) {
        checkVenue(venueId);
        String content = text == null ? "" : text.strip();
        if (content.isEmpty() && image == null) {
            throw ApiException.badRequest("POST_EMPTY", "Bài đăng cần có nội dung hoặc ảnh");
        }
        if (content.length() > MAX_POST_CHARS) {
            throw ApiException.badRequest("POST_TOO_LONG", "Bài đăng dài quá " + MAX_POST_CHARS + " ký tự");
        }
        String checkedUrl = checkUrl(url);
        String key = image == null ? null : store(image, imageType(image));
        return inTransactionOrDelete(key, () -> create(actorId, venueId, "POST", ADMIN_CHANNEL, checkedUrl, key,
                content.isEmpty() ? null : content, postedOn, JobTypes.READ_POST));
    }

    /**
     * Owner's post (link optional, text and/or image): OWNER source + read_post job. The worker compares it
     * with current data and the owner confirms the changes. A link alone can't be read yet (no crawler).
     */
    public SourceCreated ownerSubmit(long ownerId, long venueId, String text, byte[] image, String url) {
        checkVenue(venueId);
        String content = text == null ? "" : text.strip();
        String checkedUrl = checkUrl(url);
        if (content.isEmpty() && image == null) {
            throw ApiException.badRequest(checkedUrl != null ? "SOURCE_LINK_ONLY" : "POST_EMPTY",
                    checkedUrl != null
                            ? "Hệ thống chưa đọc được bài chỉ có đường dẫn; hãy gửi kèm ảnh bảng giá hoặc dán nội dung bài"
                            : "Bài gửi cần có nội dung hoặc ảnh");
        }
        if (content.length() > MAX_POST_CHARS) {
            throw ApiException.badRequest("POST_TOO_LONG", "Bài đăng dài quá " + MAX_POST_CHARS + " ký tự");
        }
        String key = image == null ? null : store(image, imageType(image));
        return inTransactionOrDelete(key, () -> create(ownerId, venueId, "OWNER", OWNER_CHANNEL, checkedUrl, key,
                content.isEmpty() ? null : content, null, JobTypes.READ_POST));
    }

    public SourcePage list(Long venueId, int limit) {
        return list(ADMIN_CHANNEL, venueId, limit);
    }

    /** The owner's submissions for one venue. */
    public SourcePage listOwner(long venueId, int limit) {
        return list(OWNER_CHANNEL, venueId, limit);
    }

    private SourcePage list(String channel, Long venueId, int limit) {
        List<SourceRow> items = jdbc.sql("""
                SELECT s.id, s.venue_id, v.name AS venue_name, v.slug AS venue_slug, s.kind, s.channel, s.url,
                       s.file_key IS NOT NULL AS has_file, left(s.content_text, 240) AS preview,
                       s.posted_at, s.collected_at, s.result,
                       j.id AS job_id, j.status AS job_status, j.attempts AS job_attempts, j.last_error AS job_error,
                       (SELECT count(*) FROM proposals p WHERE p.source_id = s.id) AS proposals,
                       (SELECT count(*) FROM proposals p
                        WHERE p.source_id = s.id AND p.status IN ('PENDING', 'AWAITING_OWNER')) AS pending,
                       (SELECT min(p.id) FROM proposals p
                        WHERE p.source_id = s.id AND p.status IN ('PENDING', 'AWAITING_OWNER')) AS first_pending
                FROM sources s
                LEFT JOIN venues v ON v.id = s.venue_id
                LEFT JOIN LATERAL (SELECT id, status, attempts, last_error FROM jobs
                                   WHERE type IN ('extract_price', 'read_post')
                                     AND payload ->> 'sourceId' = s.id::text
                                   ORDER BY id DESC LIMIT 1) j ON true
                WHERE s.channel = :channel AND (CAST(:venue AS bigint) IS NULL OR s.venue_id = :venue)
                ORDER BY s.id DESC
                LIMIT :limit
                """)
                .param("channel", channel)
                .param("venue", venueId)
                .param("limit", limit)
                .query((rs, i) -> new SourceRow(rs.getLong("id"), (Long) rs.getObject("venue_id"),
                        rs.getString("venue_name"), rs.getString("venue_slug"), rs.getString("kind"),
                        rs.getString("channel"), rs.getString("url"), rs.getBoolean("has_file"),
                        rs.getString("preview"), rs.getObject("posted_at", OffsetDateTime.class),
                        rs.getObject("collected_at", OffsetDateTime.class), rs.getString("result"),
                        (Long) rs.getObject("job_id"), rs.getString("job_status"),
                        (Integer) rs.getObject("job_attempts"), rs.getString("job_error"), rs.getLong("proposals"),
                        rs.getLong("pending"), (Long) rs.getObject("first_pending")))
                .list();
        return new SourcePage(items);
    }

    /** Original source file (shown next to the proposal on the review page). */
    public StoredFile file(long sourceId) {
        String key = jdbc.sql("SELECT file_key FROM sources WHERE id = ?").param(sourceId).query(String.class)
                .optional()
                .orElseThrow(() -> ApiException.notFound("SOURCE_FILE_NOT_FOUND", "Nguồn này không có ảnh"));
        try {
            return storage.get(key);
        } catch (StoredFileNotFoundException e) {
            throw ApiException.notFound("SOURCE_FILE_NOT_FOUND", "Không tìm thấy ảnh trong kho tệp");
        }
    }

    /** Venue of a source (for owner access checks). */
    public java.util.Optional<Long> venueOf(long sourceId) {
        return jdbc.sql("SELECT venue_id FROM sources WHERE id = ?").param(sourceId).query(Long.class).optional();
    }

    private SourceCreated create(long actorId, long venueId, String kind, String channel, String url, String fileKey,
            String text, LocalDate postedOn, String jobType) {
        OffsetDateTime posted = postedOn == null ? null
                : ZonedDateTime.of(postedOn.atStartOfDay(), clock.getZone()).toOffsetDateTime();
        long sourceId = jdbc.sql("""
                INSERT INTO sources (venue_id, kind, channel, url, file_key, content_text, posted_at, collected_at)
                VALUES (:venue, :kind, :channel, :url, :file, :text, :posted, :now)
                RETURNING id
                """)
                .param("venue", venueId)
                .param("kind", kind)
                .param("channel", channel)
                .param("url", url)
                .param("file", fileKey)
                .param("text", text)
                .param("posted", posted)
                .param("now", OffsetDateTime.now(clock))
                .query(Long.class)
                .single();
        long jobId = jobs.enqueue(jobType, Map.of("sourceId", sourceId), jobType + ":" + sourceId).orElseThrow();
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("venueId", venueId);
        after.put("kind", kind);
        after.put("channel", channel);
        after.put("fileKey", fileKey);
        after.put("url", url);
        after.put("jobId", jobId);
        audit.record(actorId, "SOURCE_CREATED", "source", sourceId, null, after);
        return new SourceCreated(sourceId, jobId);
    }

    private SourceCreated inTransactionOrDelete(String key, java.util.function.Supplier<SourceCreated> work) {
        try {
            return tx.execute(s -> work.get());
        } catch (RuntimeException e) {
            if (key != null) {
                try {
                    storage.delete(key);
                } catch (RuntimeException ignored) {
                    // an orphaned file only wastes space
                }
            }
            throw e;
        }
    }

    private String store(byte[] bytes, String mime) {
        LocalDate today = LocalDate.now(clock);
        String ext = switch (mime) {
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> "jpg";
        };
        String key = "sources/%d/%02d/%s.%s".formatted(today.getYear(), today.getMonthValue(), UUID.randomUUID(), ext);
        storage.put(key, bytes, mime);
        return key;
    }

    private void checkVenue(long venueId) {
        String status = jdbc.sql("SELECT status FROM venues WHERE id = ?").param(venueId).query(String.class)
                .optional()
                .orElseThrow(() -> ApiException.notFound("VENUE_NOT_FOUND", "Không tìm thấy quán"));
        if ("MERGED".equals(status)) {
            throw ApiException.conflict("VENUE_MERGED", "Quán đã được gộp vào quán khác, hãy chọn quán chính");
        }
    }

    private static String checkUrl(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String u = url.trim();
        if (!HTTPS_URL.matcher(u).matches() || u.length() > 1000) {
            throw ApiException.badRequest("SOURCE_URL_INVALID", "Đường dẫn nguồn phải bắt đầu bằng https://");
        }
        return u;
    }

    /** Detects the image type from magic bytes (never trusts the extension or browser Content-Type). */
    public static String imageType(byte[] b) {
        if (b == null || b.length == 0) {
            throw ApiException.badRequest("IMAGE_EMPTY", "Chưa chọn ảnh");
        }
        if (b.length > MAX_IMAGE_BYTES) {
            throw ApiException.badRequest("IMAGE_TOO_LARGE", "Ảnh lớn hơn 10 MB");
        }
        if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        throw ApiException.badRequest("IMAGE_TYPE", "Chỉ nhận ảnh JPG, PNG hoặc WebP");
    }
}
