package vn.musicbox.ingestion.worker;

import java.time.Clock;
import java.time.OffsetDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.musicbox.ingestion.apify.ApifyClient;
import vn.musicbox.ingestion.apify.ApifyClient.ApifyException;
import vn.musicbox.job.Job;
import vn.musicbox.job.JobFailedException;
import vn.musicbox.job.JobHandler;
import vn.musicbox.job.JobTypes;
import vn.musicbox.shared.storage.FileStorage;
import vn.musicbox.shared.storage.Images;

/**
 * Stores the profile picture of one fanpage (Apify pages actor) as {@code venue_pages.avatar_key}, the venue
 * avatar unless someone uploaded one. A page without a picture only records the attempt, so the scheduler
 * waits 30 days before asking again. Payload: {@code {"venuePageId": ...}}.
 */
@Component
@Profile("worker")
public class PageAvatarHandler implements JobHandler {

    static final int MAX_AVATAR_BYTES = 2 * 1024 * 1024;

    private static final Logger log = LoggerFactory.getLogger(PageAvatarHandler.class);

    private record Page(long id, long venueId, String url, String avatarKey, String venueStatus) {
    }

    private final JdbcClient jdbc;
    private final ApifyClient apify;
    private final FileStorage storage;
    private final Clock clock;

    public PageAvatarHandler(JdbcClient jdbc, ApifyClient apify, FileStorage storage, Clock clock) {
        this.jdbc = jdbc;
        this.apify = apify;
        this.storage = storage;
        this.clock = clock;
    }

    @Override
    public String type() {
        return JobTypes.PAGE_AVATAR;
    }

    @Override
    public void handle(Job job) {
        long pageId = job.longParam("venuePageId");
        Page page = jdbc.sql("""
                SELECT vp.id, vp.venue_id, vp.page_url, vp.avatar_key, v.status
                FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE vp.id = ?
                """)
                .param(pageId)
                .query((rs, i) -> new Page(rs.getLong("id"), rs.getLong("venue_id"), rs.getString("page_url"),
                        rs.getString("avatar_key"), rs.getString("status")))
                .optional()
                .orElseThrow(() -> JobFailedException.permanent("Không tìm thấy fanpage #" + pageId));
        if (!"ACTIVE".equals(page.venueStatus())) {
            log.info("Avatar skipped: venue {} is {}", page.venueId(), page.venueStatus());
            return;
        }
        if (!apify.configured()) {
            throw JobFailedException.permanent("Chưa cấu hình APIFY_TOKEN cho worker");
        }
        String url;
        try {
            url = apify.pageAvatarUrl(page.url());
        } catch (ApifyException e) {
            throw e.retryable() ? JobFailedException.retryable(e.getMessage(), null)
                    : JobFailedException.permanent(e.getMessage());
        }
        String key = url == null ? null
                : Images.storeIfImage(storage, "avatars", apify.download(url, MAX_AVATAR_BYTES));
        OffsetDateTime now = OffsetDateTime.now(clock);
        // the page URL may have changed while Apify ran: then this picture belongs to the old page
        int updated = jdbc.sql("""
                UPDATE venue_pages SET avatar_key = coalesce(:key, avatar_key), avatar_checked_at = :now
                WHERE id = :id AND page_url = :url
                """)
                .param("key", key)
                .param("now", now)
                .param("id", page.id())
                .param("url", page.url())
                .update();
        if (key != null && updated == 0) {
            storage.delete(key);
        } else if (key != null && page.avatarKey() != null) {
            storage.delete(page.avatarKey());
        }
        log.info("Avatar of page {} (venue {}): {}", page.id(), page.venueId(),
                key == null ? "none" : updated == 0 ? "page changed, dropped" : "stored");
    }
}
