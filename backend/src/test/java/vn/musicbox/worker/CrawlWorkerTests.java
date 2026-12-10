package vn.musicbox.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

import vn.musicbox.InMemoryFileStorage;
import vn.musicbox.MutableClock;
import vn.musicbox.ingestion.apify.ApifyClient.ApifyException;
import vn.musicbox.ingestion.apify.ApifyClient.Post;
import vn.musicbox.ingestion.worker.CrawlScheduler;
import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobRunner;
import vn.musicbox.job.JobTypes;
import vn.musicbox.llm.LlmResults.PostResult;

/** Fanpage collection with a fake Apify, running as the real musicbox_worker role. */
@WorkerIntegrationTest
class CrawlWorkerTests {

    private static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3, 4 };
    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 12, 10, 10, 0, 0, 0, ZoneOffset.ofHours(7));

    @Autowired
    JobQueue queue;

    @Autowired
    JobRunner runner;

    @Autowired
    JdbcClient jdbc;     // role musicbox_worker

    @Autowired
    FakeApifyClient apify;

    @Autowired
    FakeLlmGateway llm;

    @Autowired
    InMemoryFileStorage storage;

    @Autowired
    CrawlScheduler scheduler;

    @Autowired
    MutableClock clock;

    @Autowired
    PostgreSQLContainer postgres;

    private JdbcClient owner;
    private long pageId;
    private long venueId;

    @BeforeEach
    void setUp() {
        owner = WorkerSupport.owner(postgres);
        owner.sql("DELETE FROM jobs").update();
        owner.sql("DELETE FROM proposals WHERE source_id IN (SELECT id FROM sources WHERE channel = 'APIFY')").update();
        owner.sql("DELETE FROM sources WHERE channel = 'APIFY'").update();
        owner.sql("UPDATE venue_pages SET last_post_at = NULL").update();
        Map<String, Object> page = owner.sql("""
                SELECT vp.id, vp.venue_id FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE v.status = 'ACTIVE' ORDER BY vp.id LIMIT 1""").query().singleRow();
        pageId = ((Number) page.get("id")).longValue();
        venueId = ((Number) page.get("venue_id")).longValue();
        apify.reset();
        llm.reset();
        llm.post = (text, venue) -> new PostResult("IRRELEVANT", 0.9, null, List.of(), null, "Không liên quan");
        clock.set(NOW.toLocalDateTime());
    }

    @AfterEach
    void tearDown() {
        clock.reset();
        apify.reset();
        llm.reset();
    }

    private long crawl() {
        long job = queue.enqueue(JobTypes.CRAWL, Map.of("venuePageId", pageId), null).orElseThrow();
        runner.runPending();
        return job;
    }

    private static Post post(String id, int daysAgo, String text, String... images) {
        return new Post(id, "https://www.facebook.com/page/posts/" + id, text, NOW.minusDays(daysAgo),
                List.of(images));
    }

    private List<Map<String, Object>> apifySources() {
        return owner.sql("""
                SELECT id, external_post_id, file_key, content_text, venue_id, kind
                FROM sources WHERE channel = 'APIFY' ORDER BY posted_at""").query().listOfRows();
    }

    @Test
    void newPostsBecomeSourcesWithReadPostJobs() {
        apify.images.put("https://cdn/a.jpg", JPEG);
        apify.posts = List.of(
                post("p1", 2, "Bảng giá mới từ 15/12", "https://cdn/a.jpg"),
                post("p2", 20, "Quá cũ, ngoài 14 ngày đầu"),
                post("p3", 1, "  "),                                       // nothing to read
                post("p4", 1, "Khai trương cơ sở mới", "https://cdn/not-an-image.jpg"));
        apify.images.put("https://cdn/not-an-image.jpg", "<html>".getBytes());

        long job = crawl();

        assertThat(status(job)).isEqualTo("DONE");
        assertThat(apify.calls).containsExactly(pageUrl() + "|2026-11-26");     // first run: 14 days back
        List<Map<String, Object>> rows = apifySources();
        assertThat(rows).extracting(r -> r.get("external_post_id")).containsExactly("p1", "p4");
        assertThat(rows).allSatisfy(r -> {
            assertThat(((Number) r.get("venue_id")).longValue()).isEqualTo(venueId);
            assertThat(r.get("kind")).isEqualTo("POST");
        });
        String key = (String) rows.get(0).get("file_key");
        assertThat(key).startsWith("sources/2026/12/").endsWith(".jpg");
        assertThat(storage.contains(key)).isTrue();
        assertThat(rows.get(1).get("file_key")).isNull();                   // bad image: text kept
        assertThat(owner.sql("SELECT count(*) FROM jobs WHERE type = 'read_post' AND status = 'DONE'")
                .query(Long.class).single()).isEqualTo(2);
        assertThat(lastPostAt()).isEqualTo(NOW.minusDays(1).toInstant());
    }

    @Test
    void secondRunSkipsKnownAndOlderPosts() {
        apify.posts = List.of(post("p1", 3, "Giá mới"));
        crawl();
        apify.posts = List.of(post("p1", 3, "Giá mới"), post("p0", 5, "Bài cũ hơn mốc"), post("p5", 1, "Ưu đãi"));
        crawl();
        assertThat(apify.calls.get(1)).isEqualTo(pageUrl() + "|2026-12-07");     // since = last_post_at
        assertThat(apifySources()).extracting(r -> r.get("external_post_id")).containsExactly("p1", "p5");
    }

    @Test
    void badTokenFailsAtOnceAndOutageIsRetried() {
        apify.error = new ApifyException("APIFY_TOKEN không hợp lệ hoặc hết hạn (HTTP 401)", false);
        long bad = crawl();
        assertThat(status(bad)).isEqualTo("FAILED");
        assertThat(error(bad)).contains("APIFY_TOKEN").doesNotContain("Bearer");

        apify.error = new ApifyException("Apify trả lỗi HTTP 503", true);
        long down = crawl();
        assertThat(status(down)).isEqualTo("PENDING");
        assertThat(error(down)).contains("503");
    }

    @Test
    void noTokenNoScheduledJobsAndAManualJobSaysWhy() {
        apify.configured = false;
        assertThat(scheduler.queueAll(LocalDateTime.of(2026, 12, 10, 7, 30))).isZero();
        long job = crawl();
        assertThat(status(job)).isEqualTo("FAILED");
        assertThat(error(job)).contains("APIFY_TOKEN");
        assertThat(apify.calls).isEmpty();
    }

    @Test
    void schedulerQueuesEachActivePageOncePerRound() {
        long active = owner.sql("""
                SELECT count(*) FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE v.status = 'ACTIVE' AND NOT vp.connected""").query(Long.class).single();
        assertThat(active).isPositive();
        assertThat(scheduler.queueAll(LocalDateTime.of(2026, 12, 10, 7, 30))).isEqualTo(active);
        assertThat(scheduler.queueAll(LocalDateTime.of(2026, 12, 10, 7, 31))).isZero();      // same round
        assertThat(scheduler.queueAll(LocalDateTime.of(2026, 12, 10, 19, 30))).isEqualTo(active);
        assertThat(owner.sql("SELECT dedup_key FROM jobs WHERE type = 'crawl' ORDER BY id LIMIT 1")
                .query(String.class).single()).matches("crawl:\\d+:2026-12-10:am");
    }

    @Test
    void hiddenVenueIsSkipped() {
        owner.sql("UPDATE venues SET status = 'HIDDEN' WHERE id = ?").param(venueId).update();
        try {
            apify.posts = List.of(post("p1", 1, "Giá mới"));
            long job = crawl();
            assertThat(status(job)).isEqualTo("DONE");
            assertThat(apify.calls).isEmpty();
        } finally {
            owner.sql("UPDATE venues SET status = 'ACTIVE' WHERE id = ?").param(venueId).update();
        }
    }

    private String pageUrl() {
        return owner.sql("SELECT page_url FROM venue_pages WHERE id = ?").param(pageId).query(String.class).single();
    }

    private java.time.Instant lastPostAt() {
        return owner.sql("SELECT last_post_at FROM venue_pages WHERE id = ?").param(pageId)
                .query(OffsetDateTime.class).single().toInstant();
    }

    private String status(long job) {
        return owner.sql("SELECT status FROM jobs WHERE id = ?").param(job).query(String.class).single();
    }

    private String error(long job) {
        return owner.sql("SELECT last_error FROM jobs WHERE id = ?").param(job).query(String.class).single();
    }
}
