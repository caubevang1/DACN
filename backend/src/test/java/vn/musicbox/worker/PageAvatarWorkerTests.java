package vn.musicbox.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

import vn.musicbox.InMemoryFileStorage;
import vn.musicbox.ingestion.apify.ApifyClient.ApifyException;
import vn.musicbox.ingestion.worker.CrawlScheduler;
import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobRunner;
import vn.musicbox.job.JobTypes;

/** Fanpage profile picture as venue avatar, with a fake Apify, running as the real musicbox_worker role. */
@WorkerIntegrationTest
class PageAvatarWorkerTests {

    private static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3, 4 };
    private static final String PIC = "https://scontent.example/avatar.jpg";

    @Autowired
    JobQueue queue;

    @Autowired
    JobRunner runner;

    @Autowired
    FakeApifyClient apify;

    @Autowired
    InMemoryFileStorage storage;

    @Autowired
    CrawlScheduler scheduler;

    @Autowired
    PostgreSQLContainer postgres;

    private JdbcClient owner;
    private long pageId;
    private long venueId;
    private String pageUrl;

    @BeforeEach
    void setUp() {
        owner = WorkerSupport.owner(postgres);
        owner.sql("DELETE FROM jobs").update();
        owner.sql("UPDATE venue_pages SET avatar_key = NULL, avatar_checked_at = NULL").update();
        owner.sql("UPDATE venues SET avatar_key = NULL").update();
        Map<String, Object> page = owner.sql("""
                SELECT vp.id, vp.venue_id, vp.page_url FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE v.status = 'ACTIVE' ORDER BY vp.id LIMIT 1""").query().singleRow();
        pageId = ((Number) page.get("id")).longValue();
        venueId = ((Number) page.get("venue_id")).longValue();
        pageUrl = (String) page.get("page_url");
        apify.reset();
    }

    @AfterEach
    void tearDown() {
        apify.reset();
    }

    @Test
    void storesThePictureAndReplacesTheOldOne() {
        apify.avatars.put(pageUrl, PIC);
        apify.images.put(PIC, JPEG);
        assertThat(status(run())).isEqualTo("DONE");
        String first = avatarKey();
        assertThat(first).startsWith("avatars/").endsWith(".jpg");
        assertThat(storage.contains(first)).isTrue();
        assertThat(checkedAt()).isNotNull();

        assertThat(status(run())).isEqualTo("DONE");
        String second = avatarKey();
        assertThat(second).isNotEqualTo(first);
        assertThat(storage.contains(first)).isFalse();
        assertThat(storage.contains(second)).isTrue();
    }

    @Test
    void pageWithoutPictureOnlyRecordsTheAttempt() {
        assertThat(status(run())).isEqualTo("DONE");
        assertThat(avatarKey()).isNull();
        assertThat(checkedAt()).isNotNull();
    }

    @Test
    void unreadableImageKeepsThePreviousPicture() {
        owner.sql("UPDATE venue_pages SET avatar_key = 'avatars/old.jpg' WHERE id = ?").param(pageId).update();
        apify.avatars.put(pageUrl, PIC);
        apify.images.put(PIC, "<html>".getBytes());
        assertThat(status(run())).isEqualTo("DONE");
        assertThat(avatarKey()).isEqualTo("avatars/old.jpg");
    }

    @Test
    void apifyOutageIsRetried() {
        apify.error = new ApifyException("Apify trả lỗi HTTP 503", true);
        long job = run();
        assertThat(status(job)).isEqualTo("PENDING");
        assertThat(checkedAt()).isNull();
    }

    @Test
    void schedulerQueuesDuePagesOncePerMonthAndSkipsUploads() {
        long due = owner.sql("""
                SELECT count(*) FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE v.status = 'ACTIVE'""").query(Long.class).single();
        scheduler.queueAll(LocalDateTime.of(2026, 12, 10, 7, 30));
        assertThat(avatarJobs()).isEqualTo(due);
        scheduler.queueAll(LocalDateTime.of(2026, 12, 10, 19, 30));
        assertThat(avatarJobs()).isEqualTo(due);                // same month: no second run

        owner.sql("DELETE FROM jobs").update();
        owner.sql("UPDATE venue_pages SET avatar_checked_at = ?")
                .param(OffsetDateTime.parse("2027-01-05T08:00:00+07:00")).update();
        owner.sql("UPDATE venues SET avatar_key = 'avatars/upload.jpg' WHERE id = ?").param(venueId).update();
        owner.sql("UPDATE venue_pages SET avatar_checked_at = NULL WHERE venue_id = ?").param(venueId).update();
        scheduler.queueAll(LocalDateTime.of(2027, 1, 10, 7, 30));
        assertThat(avatarJobs()).isZero();                      // recently checked, or an upload is shown
    }

    @Test
    void hiddenVenueIsSkipped() {
        owner.sql("UPDATE venues SET status = 'HIDDEN' WHERE id = ?").param(venueId).update();
        try {
            apify.avatars.put(pageUrl, PIC);
            assertThat(status(run())).isEqualTo("DONE");
            assertThat(apify.calls).isEmpty();
        } finally {
            owner.sql("UPDATE venues SET status = 'ACTIVE' WHERE id = ?").param(venueId).update();
        }
    }

    private long run() {
        long job = queue.enqueue(JobTypes.PAGE_AVATAR, Map.of("venuePageId", pageId), null).orElseThrow();
        runner.runPending();
        return job;
    }

    private long avatarJobs() {
        return owner.sql("SELECT count(*) FROM jobs WHERE type = 'page_avatar'").query(Long.class).single();
    }

    private String avatarKey() {
        return owner.sql("SELECT avatar_key FROM venue_pages WHERE id = ?").param(pageId).query(String.class)
                .optional().orElse(null);
    }

    private OffsetDateTime checkedAt() {
        return owner.sql("SELECT avatar_checked_at FROM venue_pages WHERE id = ?").param(pageId)
                .query(OffsetDateTime.class).optional().orElse(null);
    }

    private String status(long job) {
        return owner.sql("SELECT status FROM jobs WHERE id = ?").param(job).query(String.class).single();
    }
}
