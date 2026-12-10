package vn.musicbox.venue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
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

/** Saved venues, quick filters (deal, overnight, chain) and today's hours in results, on seed data. */
@ApiIntegrationTest
class SavedAndQuickFilterTests {

    private static final String DEMO = "music-box-mau-cau-giay";     // 09:00 - 02:00 daily
    private static final String LICI = "lici-music-box";             // 09:00 - 00:00
    private static final String SOL = "sol-music-box";               // 24 hours

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void resultsSayUntilWhenOpenAndFromWhenClosed() throws Exception {
        clock.set(LocalDateTime.of(2026, 12, 10, 20, 0));      // Thursday evening
        search("q=music box mau")
                .andExpect(jsonPath("$.items[?(@.slug == '" + DEMO + "')].closesAt", hasItem("02:00:00")))
                .andExpect(jsonPath("$.items[?(@.slug == '" + DEMO + "')].opensAt", hasItem((Object) null)));
        search("q=sol")
                .andExpect(jsonPath("$.items[?(@.slug == '" + SOL + "')].openNow", hasItem(true)))
                .andExpect(jsonPath("$.items[?(@.slug == '" + SOL + "')].closesAt", hasItem((Object) null)));

        clock.set(LocalDateTime.of(2026, 12, 11, 1, 0));       // 01:00 Friday: Thursday's range still runs
        search("q=music box mau")
                .andExpect(jsonPath("$.items[?(@.slug == '" + DEMO + "')].closesAt", hasItem("02:00:00")));

        clock.set(LocalDateTime.of(2026, 12, 10, 8, 0));
        search("q=music box mau")
                .andExpect(jsonPath("$.items[?(@.slug == '" + DEMO + "')].closesAt", hasItem((Object) null)))
                .andExpect(jsonPath("$.items[?(@.slug == '" + DEMO + "')].opensAt", hasItem("2026-12-10T09:00:00")));
    }

    @Test
    void quickFiltersMatchTheData() throws Exception {
        List<String> overnight = slugs("overnight=true&size=200");
        assertThat(overnight).contains(DEMO, SOL).doesNotContain(LICI);       // closing at midnight is not overnight

        clock.set(LocalDateTime.of(2026, 12, 10, 12, 0));
        long deals = jdbc.sql("""
                SELECT count(DISTINCT v.id) FROM venues v JOIN events e ON e.venue_id = v.id
                WHERE v.status = 'ACTIVE' AND e.type = 'PROMOTION' AND e.start_date <= DATE '2026-12-10'
                  AND e.end_date >= DATE '2026-12-10'""").query(Long.class).single();
        search("promotion=true&size=200").andExpect(jsonPath("$.total").value(deals));

        String body = search("chain=lici&size=200").andReturn().getResponse().getContentAsString();
        List<String> chains = JsonPath.read(body, "$.items[*].chain.slug");
        assertThat(chains).isNotEmpty().allMatch("lici"::equals);
        search("chain=khong-co").andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void chainPageHasLatestClose() throws Exception {
        mvc.perform(get("/api/chains/lici"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latestClose").isString());
    }

    @Test
    void usersSaveAndUnsaveActiveVenues() throws Exception {
        String token = register();
        long demo = venueId(DEMO);
        mvc.perform(get("/api/me/saved/ids")).andExpect(status().isUnauthorized());

        mvc.perform(as(token, put("/api/me/saved/" + demo))).andExpect(status().isNoContent());
        mvc.perform(as(token, put("/api/me/saved/" + demo))).andExpect(status().isNoContent());     // twice is fine
        mvc.perform(as(token, get("/api/me/saved/ids")))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0]").value(demo));
        mvc.perform(as(token, get("/api/me/saved")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].slug").value(DEMO));

        long hidden = venueId("karaoke-royal-ktv");
        mvc.perform(as(token, put("/api/me/saved/" + hidden))).andExpect(status().isNotFound());
        mvc.perform(as(token, put("/api/me/saved/999999999"))).andExpect(status().isNotFound());

        mvc.perform(as(token, delete("/api/me/saved/" + demo))).andExpect(status().isNoContent());
        mvc.perform(as(token, get("/api/me/saved")))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.items[*].slug", not(hasItem(DEMO))));
    }

    @Test
    void savedVenuesTakeTheSearchFilters() throws Exception {
        String token = register();
        mvc.perform(as(token, put("/api/me/saved/" + venueId(DEMO)))).andExpect(status().isNoContent());
        mvc.perform(as(token, put("/api/me/saved/" + venueId(LICI)))).andExpect(status().isNoContent());

        mvc.perform(as(token, get("/api/me/saved?chain=lici")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].slug").value(LICI));
        mvc.perform(as(token, get("/api/me/saved?overnight=true")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].slug").value(DEMO));
        mvc.perform(as(token, get("/api/me/saved?people=0"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/me/saved")).andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.ResultActions search(String query) throws Exception {
        return mvc.perform(get("/api/venues?" + query)).andExpect(status().isOk());
    }

    private List<String> slugs(String query) throws Exception {
        return JsonPath.read(search(query).andReturn().getResponse().getContentAsString(), "$.items[*].slug");
    }

    private long venueId(String slug) {
        return jdbc.sql("SELECT id FROM venues WHERE slug = ?").param(slug).query(Long.class).single();
    }

    private String register() throws Exception {
        String email = "luu-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"email": "%s", "password": "matkhau123", "displayName": "Người lưu"}""".formatted(email)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder req) {
        return req.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
