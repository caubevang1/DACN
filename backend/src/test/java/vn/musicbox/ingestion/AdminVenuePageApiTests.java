package vn.musicbox.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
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
        jdbc.sql("DELETE FROM jobs WHERE type = 'crawl'").update();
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
    void onlyAdmins() throws Exception {
        mvc.perform(get("/api/admin/venue-pages")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/venue-pages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("khach@example.com")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/venue-pages/" + pageId + "/crawl")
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
