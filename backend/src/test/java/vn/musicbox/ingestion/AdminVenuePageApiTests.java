package vn.musicbox.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import vn.musicbox.ApiIntegrationTest;
import vn.musicbox.MutableClock;

/** Admin fanpage list, "collect now", and the fanpage label data on the venue page. */
@ApiIntegrationTest
class AdminVenuePageApiTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MutableClock clock;

    private String admin;
    private long pageId;
    private long venueId;
    private String slug;

    @BeforeEach
    void setUp() throws Exception {
        clock.set(LocalDateTime.of(2026, 12, 10, 10, 0));
        admin = token("admin@example.com");
        var row = jdbc.sql("""
                SELECT vp.id, v.id AS venue_id, v.slug FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE v.status = 'ACTIVE' ORDER BY vp.id LIMIT 1""").query().singleRow();
        pageId = ((Number) row.get("id")).longValue();
        venueId = ((Number) row.get("venue_id")).longValue();
        slug = (String) row.get("slug");
    }

    @AfterEach
    void tearDown() {
        clock.reset();
        jdbc.sql("DELETE FROM jobs WHERE type IN ('crawl', 'page_avatar')").update();
        jdbc.sql("UPDATE venues SET avatar_key = NULL").update();
        jdbc.sql("UPDATE venue_pages SET avatar_key = NULL").update();
        jdbc.sql("DELETE FROM events WHERE source_id IN (SELECT id FROM sources WHERE external_post_id LIKE 'test-%')")
                .update();
        jdbc.sql("DELETE FROM sources WHERE external_post_id LIKE 'test-%'").update();
    }

    @Test
    void listShowsPagesWithLastRun() throws Exception {
        mvc.perform(auth(post("/api/admin/venue-pages/" + pageId + "/crawl"))).andExpect(status().isAccepted());
        String body = mvc.perform(auth(get("/api/admin/venue-pages")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(greaterThan(20)))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<java.util.List<String>>read(body, "$[?(@.id == " + pageId + ")].lastJobStatus"))
                .containsExactly("PENDING");
        assertThat(JsonPath.<java.util.List<String>>read(body, "$[?(@.id == " + pageId + ")].venueSlug"))
                .containsExactly(slug);
    }

    @Test
    void collectNowIsQueuedOncePerMinute() throws Exception {
        String res = mvc.perform(auth(post("/api/admin/venue-pages/" + pageId + "/crawl")))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        long jobId = ((Number) JsonPath.read(res, "$.jobId")).longValue();
        assertThat(jdbc.sql("SELECT payload ->> 'venuePageId' FROM jobs WHERE id = ? AND type = 'crawl'")
                .param(jobId).query(String.class).single()).isEqualTo(String.valueOf(pageId));

        mvc.perform(auth(post("/api/admin/venue-pages/" + pageId + "/crawl")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CRAWL_ALREADY_QUEUED"));
        clock.set(LocalDateTime.of(2026, 12, 10, 10, 1));
        mvc.perform(auth(post("/api/admin/venue-pages/" + pageId + "/crawl"))).andExpect(status().isAccepted());

        mvc.perform(auth(post("/api/admin/venue-pages/999999/crawl"))).andExpect(status().isNotFound());
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE action = 'CRAWL_REQUESTED' AND entity_id = ?")
                .param(pageId).query(Long.class).single()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void listPreviewsTheNewestPost() throws Exception {
        jdbc.sql("""
                INSERT INTO sources (venue_id, kind, channel, external_post_id, url, content_text, posted_at)
                VALUES (?, 'POST', 'APIFY', 'test-old', 'https://www.facebook.com/x/posts/2', 'Bài cũ', ?),
                       (?, 'POST', 'APIFY', 'test-new', 'https://www.facebook.com/x/posts/3', ?, ?)""")
                .params(venueId, OffsetDateTime.of(2026, 12, 1, 9, 0, 0, 0, ZoneOffset.ofHours(7)),
                        venueId, "Mới ".repeat(100), OffsetDateTime.of(2026, 12, 9, 9, 0, 0, 0, ZoneOffset.ofHours(7)))
                .update();
        String body = mvc.perform(auth(get("/api/admin/venue-pages"))).andReturn().getResponse().getContentAsString();
        String preview = JsonPath.<java.util.List<String>>read(body, "$[?(@.id == " + pageId + ")].latestPostText").get(0);
        assertThat(preview).startsWith("Mới ").hasSize(160);
    }

    @Test
    void collectAllQueuesEveryEligiblePageOnce() throws Exception {
        long eligible = jdbc.sql("""
                SELECT count(*) FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE v.status = 'ACTIVE' AND NOT vp.connected""").query(Long.class).single();
        mvc.perform(auth(post("/api/admin/venue-pages/crawl-all")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.queued").value(eligible))
                .andExpect(jsonPath("$.pages").value(eligible));
        assertThat(jdbc.sql("SELECT count(*) FROM jobs WHERE type = 'crawl'").query(Long.class).single())
                .isEqualTo(eligible);
        // same minute: nothing new
        mvc.perform(auth(post("/api/admin/venue-pages/crawl-all")))
                .andExpect(jsonPath("$.queued").value(0));
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE action = 'CRAWL_ALL_REQUESTED'")
                .query(Long.class).single()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void fetchAvatarsQueuesEveryActivePageWithoutAnUpload() throws Exception {
        jdbc.sql("UPDATE venues SET avatar_key = 'avatars/upload.png' WHERE id = ?").param(venueId).update();
        long eligible = jdbc.sql("""
                SELECT count(*) FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                WHERE v.status = 'ACTIVE' AND v.avatar_key IS NULL""").query(Long.class).single();
        mvc.perform(auth(post("/api/admin/venue-pages/avatars")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.queued").value(eligible))
                .andExpect(jsonPath("$.pages").value(eligible));
        assertThat(jdbc.sql("SELECT count(*) FROM jobs WHERE type = 'page_avatar' AND payload ->> 'venuePageId' = ?")
                .param(String.valueOf(pageId)).query(Long.class).single()).isZero();     // upload shown: skipped
        assertThat(jdbc.sql("SELECT count(*) FROM jobs WHERE type = 'page_avatar'").query(Long.class).single())
                .isEqualTo(eligible);
        // same minute: nothing new
        mvc.perform(auth(post("/api/admin/venue-pages/avatars"))).andExpect(jsonPath("$.queued").value(0));
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE action = 'PAGE_AVATARS_REQUESTED'")
                .query(Long.class).single()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void selectedPagesAreCollectedAndTheirPicturesFetched() throws Exception {
        mvc.perform(auth(json(post("/api/admin/venue-pages/bulk-crawl"), "{\"ids\": [" + pageId + ", 999999]}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(1))
                .andExpect(jsonPath("$.skipped[0].id").value(999999))
                .andExpect(jsonPath("$.skipped[0].reason").value("Không tìm thấy fanpage"));
        assertThat(jdbc.sql("SELECT count(*) FROM jobs WHERE type = 'crawl' AND payload ->> 'venuePageId' = ?")
                .param(String.valueOf(pageId)).query(Long.class).single()).isEqualTo(1);

        jdbc.sql("UPDATE venues SET avatar_key = 'avatars/upload.png' WHERE id = ?").param(venueId).update();
        mvc.perform(auth(json(post("/api/admin/venue-pages/bulk-avatars"), "{\"ids\": [" + pageId + "]}")))
                .andExpect(jsonPath("$.done").value(0))
                .andExpect(jsonPath("$.skipped[0].reason", containsString("ảnh tải lên")));
        jdbc.sql("UPDATE venues SET avatar_key = NULL WHERE id = ?").param(venueId).update();
        mvc.perform(auth(json(post("/api/admin/venue-pages/bulk-avatars"), "{\"ids\": [" + pageId + "]}")))
                .andExpect(jsonPath("$.done").value(1));
        assertThat(jdbc.sql("SELECT count(*) FROM jobs WHERE type = 'page_avatar' AND payload ->> 'venuePageId' = ?")
                .param(String.valueOf(pageId)).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void listShowsTheAvatarShown() throws Exception {
        jdbc.sql("UPDATE venue_pages SET avatar_key = 'avatars/abcdef123456.jpg' WHERE id = ?").param(pageId).update();
        String body = mvc.perform(auth(get("/api/admin/venue-pages"))).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<java.util.List<String>>read(body, "$[?(@.id == " + pageId + ")].avatarUrl"))
                .containsExactly("/api/venues/" + venueId + "/avatar?v=abcdef12");
    }

    @Test
    void onlyAdmins() throws Exception {
        mvc.perform(get("/api/admin/venue-pages")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/venue-pages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("khach@example.com")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/venue-pages/" + pageId + "/crawl")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("khach@example.com")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/venue-pages/crawl-all")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("khach@example.com")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/venue-pages/avatars")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("khach@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void venuePageTellsWhichEventsCameFromTheFanpage() throws Exception {
        long source = jdbc.sql("""
                INSERT INTO sources (venue_id, kind, channel, external_post_id, url, content_text, posted_at)
                VALUES (?, 'POST', 'APIFY', 'test-1', 'https://www.facebook.com/x/posts/1', 'Giảm 20%', ?)
                RETURNING id""")
                .params(venueId, OffsetDateTime.of(2026, 12, 9, 9, 0, 0, 0, ZoneOffset.ofHours(7)))
                .query(Long.class).single();
        jdbc.sql("""
                INSERT INTO events (venue_id, source_id, type, title, start_date, end_date)
                VALUES (?, ?, 'PROMOTION', 'Giảm 20% cuối tuần', DATE '2026-12-09', DATE '2026-12-31')""")
                .params(venueId, source).update();
        mvc.perform(get("/api/venues/" + slug))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events[?(@.title == '%s')].sourceChannel", "Giảm 20% cuối tuần").value("APIFY"));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, String body) {
        return req.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder req) {
        return req.header(HttpHeaders.AUTHORIZATION, "Bearer " + admin);
    }

    private String token(String email) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "matkhau123"}""".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }
}
