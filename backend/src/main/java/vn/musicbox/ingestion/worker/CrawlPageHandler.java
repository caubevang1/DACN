package vn.musicbox.ingestion.worker;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import vn.musicbox.ingestion.apify.ApifyClient;
import vn.musicbox.ingestion.apify.ApifyClient.ApifyException;
import vn.musicbox.ingestion.apify.ApifyClient.Post;
import vn.musicbox.ingestion.service.SourceAdminService;
import vn.musicbox.job.Job;
import vn.musicbox.job.JobFailedException;
import vn.musicbox.job.JobHandler;
import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobTypes;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.storage.FileStorage;

/**
 * Collects new posts of one venue's fanpage: each new post (by external_post_id, newer than last_post_at)
 * becomes a source (channel APIFY) plus a read_post job in one transaction. Only the page's own posts
 * are read, never comments. Payload: {@code {"venuePageId": ...}}.
 */
@Component
@Profile("worker")
public class CrawlPageHandler implements JobHandler {

    /** First run of a page: posts of the last two weeks. */
    static final int FIRST_RUN_DAYS = 14;
    static final int MAX_IMAGE_BYTES = 10 * 1024 * 1024;
    static final int MAX_TEXT = 20_000;

    private static final Logger log = LoggerFactory.getLogger(CrawlPageHandler.class);

    private record Page(long id, long venueId, String url, OffsetDateTime lastPostAt, String venueStatus) {
    }

    private final JdbcClient jdbc;
    private final ApifyClient apify;
    private final FileStorage storage;
    private final JobQueue jobs;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final int postsPerRun;

    public CrawlPageHandler(JdbcClient jdbc, ApifyClient apify, FileStorage storage, JobQueue jobs,
            TransactionTemplate tx, Clock clock, @Value("${musicbox.apify.posts-per-run:10}") int postsPerRun) {
        this.jdbc = jdbc;
        this.apify = apify;
        this.storage = storage;
        this.jobs = jobs;
        this.tx = tx;
        this.clock = clock;
        this.postsPerRun = postsPerRun;
    }

    @Override
    public String type() {
        return JobTypes.CRAWL;
    }

    @Override
    public void handle(Job job) {
        long pageId = job.longParam("venuePageId");
        Page page = jdbc.sql("""
                SELECT vp.id, vp.venue_id, vp.page_url, vp.last_post_at, v.status
                FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE vp.id = ?
                """)
                .param(pageId)
                .query((rs, i) -> new Page(rs.getLong("id"), rs.getLong("venue_id"), rs.getString("page_url"),
                        rs.getObject("last_post_at", OffsetDateTime.class), rs.getString("status")))
                .optional()
                .orElseThrow(() -> JobFailedException.permanent("Không tìm thấy fanpage #" + pageId));
        if (!"ACTIVE".equals(page.venueStatus())) {
            log.info("Crawl skipped: venue {} is {}", page.venueId(), page.venueStatus());
            return;
        }
        if (!apify.configured()) {
            throw JobFailedException.permanent("Chưa cấu hình APIFY_TOKEN cho worker");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime since = page.lastPostAt() != null ? page.lastPostAt() : now.minusDays(FIRST_RUN_DAYS);

        List<Post> posts;
        try {
            posts = apify.posts(page.url(), since, postsPerRun);
        } catch (ApifyException e) {
            throw e.retryable() ? JobFailedException.retryable(e.getMessage(), null)
                    : JobFailedException.permanent(e.getMessage());
        }

        int created = 0;
        OffsetDateTime newest = null;
        for (Post post : posts.stream().sorted(Comparator.comparing(Post::postedAt)).toList()) {
            if (!post.postedAt().isAfter(since) || post.postedAt().isAfter(now.plusDays(1))) {
                continue;
            }
            newest = post.postedAt();
            boolean hasText = post.text() != null && !post.text().isBlank();
            if (!hasText && post.imageUrls().isEmpty()) {
                continue;
            }
            if (known(post.id())) {
                continue;
            }
            if (save(page, post, now)) {
                created++;
            }
        }
        if (newest != null) {
            jdbc.sql("""
                    UPDATE venue_pages SET last_post_at = GREATEST(coalesce(last_post_at, '-infinity'), ?)
                    WHERE id = ?
                    """).params(newest, page.id()).update();
        }
        log.info("Crawl page {} (venue {}): {} posts returned, {} new", page.id(), page.venueId(), posts.size(),
                created);
    }

    private boolean known(String externalId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM sources WHERE external_post_id = ?)").param(externalId)
                .query(Boolean.class).single();
    }

    /** Source + read_post job together; the image is stored first and removed again if the insert loses a race. */
    private boolean save(Page page, Post post, OffsetDateTime now) {
        String key = post.imageUrls().isEmpty() ? null : storeImage(post.imageUrls().getFirst(), now.toLocalDate());
        String text = post.text() == null ? null
                : post.text().length() > MAX_TEXT ? post.text().substring(0, MAX_TEXT) : post.text();
        Optional<Long> sourceId = tx.execute(s -> {
            Optional<Long> id = jdbc.sql("""
                    INSERT INTO sources (venue_id, kind, channel, external_post_id, url, file_key, content_text,
                                         posted_at, collected_at)
                    VALUES (:venue, 'POST', 'APIFY', :ext, :url, :file, :text, :posted, :now)
                    ON CONFLICT (external_post_id) DO NOTHING
                    RETURNING id
                    """)
                    .param("venue", page.venueId())
                    .param("ext", post.id())
                    .param("url", post.url())
                    .param("file", key)
                    .param("text", text)
                    .param("posted", post.postedAt())
                    .param("now", now)
                    .query(Long.class)
                    .optional();
            id.ifPresent(sid -> jobs.enqueue(JobTypes.READ_POST, Map.of("sourceId", sid), JobTypes.READ_POST + ":" + sid));
            return id;
        });
        if (sourceId == null || sourceId.isEmpty()) {
            if (key != null) {
                storage.delete(key);
            }
            return false;
        }
        return true;
    }

    /** Null when the image cannot be read; the post is still kept for its text. */
    private String storeImage(String url, LocalDate today) {
        byte[] bytes = apify.download(url, MAX_IMAGE_BYTES);
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        String mime;
        try {
            mime = SourceAdminService.imageType(bytes);
        } catch (ApiException e) {
            return null;            // not JPG/PNG/WebP
        }
        String ext = switch (mime) {
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> "jpg";
        };
        String key = "sources/%d/%02d/%s.%s".formatted(today.getYear(), today.getMonthValue(), UUID.randomUUID(), ext);
        storage.put(key, bytes, mime);
        return key;
    }
}
