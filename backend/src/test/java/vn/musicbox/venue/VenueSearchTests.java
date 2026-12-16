package vn.musicbox.venue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import vn.musicbox.ApiIntegrationTest;
import vn.musicbox.MutableClock;

/**
 * Search on seed data. 10/12/2026 is a Thursday, 11/12/2026 a Friday.
 * Demo Cau Giay venue: open 09:00 - 02:00, rooms up to 6, 30k - 110k (18:00 - 02:00 overnight).
 * Lici: 09:00 - 00:00, rooms up to 7, 34k - 129k. Sol: open 24 hours.
 * Musicbox 68: open 24 hours, rooms up to 10, 15k - 150k; Mon-Thu and Fri-Sun from 00:00, 14:00 and 18:00.
 */
@ApiIntegrationTest
class VenueSearchTests {

    private static final String DEMO = "music-box-mau-cau-giay";
    private static final String LICI = "lici-music-box";
    private static final String SOL = "sol-music-box";
    private static final String MB68 = "musicbox-68-cau-giay";
    private static final String LICI_HN = "lici-music-box-hoang-ngan";  // open 24 hours
    private static final List<String> MSBOX = List.of(                   // one price list for the 4 MSBox venues
            "music-box-xuan-thuy", "music-box-pho-vong", "music-box-vu-tong-phan", "music-box-my-dinh");
    private static final String HIDDEN = "karaoke-royal-ktv";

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

    // ---------------------------------------------------------------- location, name

    @Test
    void nearbyIsSortedByDistanceWithinRadius() throws Exception {
        String body = search("lat=21.0309&lng=105.7826&radiusKm=1")
                .andExpect(jsonPath("$.items[0].slug").value(DEMO))
                .andExpect(jsonPath("$.items[0].distanceM").value(0))
                .andReturn().getResponse().getContentAsString();
        List<Integer> distances = JsonPath.read(body, "$.items[*].distanceM");
        assertThat(distances).isSorted().allMatch(d -> d <= 1000).hasSizeGreaterThan(1);
    }

    @Test
    void nameSearchIgnoresAccentsAndCase() throws Exception {
        search("q=si me").andExpect(jsonPath("$.items[0].slug").value("si-me-music-box"));
        search("q=DAM SO").andExpect(jsonPath("$.items[0].slug").value("dam-so-musicbox"));
        search("q=lici").andExpect(jsonPath("$.items[*].slug", hasItem(LICI)));
        search("q=100%").andExpect(jsonPath("$.total").value(0));      // % is not a wildcard
    }

    @Test
    void onlyActiveVenuesAreListed() throws Exception {
        long active = jdbc.sql("SELECT count(*) FROM venues WHERE status = 'ACTIVE'").query(Long.class).single();
        search("size=200")
                .andExpect(jsonPath("$.total").value(active))
                .andExpect(jsonPath("$.items[*].slug", not(hasItem("man-mat-station-cs2"))))       // MERGED
                .andExpect(jsonPath("$.items[*].slug", not(hasItem(HIDDEN))));
    }

    @Test
    void filterByWard() throws Exception {
        String body = search("ward=Cầu Giấy&size=200").andReturn().getResponse().getContentAsString();
        List<String> wards = JsonPath.read(body, "$.items[*].ward");
        assertThat(wards).isNotEmpty().allMatch("Cầu Giấy"::equals);
        mvc.perform(get("/api/venues/wards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].ward", hasItem("Cầu Giấy")));
    }

    @Test
    void filterBySeveralWards() throws Exception {
        String body = search("ward=Cầu Giấy&ward=Láng&size=200").andReturn().getResponse().getContentAsString();
        List<String> wards = JsonPath.read(body, "$.items[*].ward");
        assertThat(wards).contains("Cầu Giấy", "Láng").allMatch(List.of("Cầu Giấy", "Láng")::contains);
    }

    @Test
    void blankWardIsIgnored() throws Exception {
        long active = jdbc.sql("SELECT count(*) FROM venues WHERE status = 'ACTIVE'").query(Long.class).single();
        search("ward=&size=200").andExpect(status().isOk()).andExpect(jsonPath("$.total").value(active));
    }

    @Test
    void wardOrNameCombinedWithPrice() throws Exception {
        // SQL fragments must stay separated ("... = :ward AND EXISTS ...")
        search("ward=Cầu Giấy&maxPrice=200000&size=200").andExpect(status().isOk());
        search("q=music&minPrice=10000&size=200").andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- group size, price, time window

    @Test
    void filterByGroupSize() throws Exception {
        // Lici L 5-7, Musicbox 68 XL 7-10, IKA up to 6, Sugoi only 1-3, demo up to 6
        assertThat(slugs("people=7")).contains(LICI, MB68).doesNotContain(DEMO, "ika-music-box", "sugoi-music-box");
        assertThat(slugs("people=6")).contains(LICI, DEMO, MB68, "ika-music-box").doesNotContain("sugoi-music-box");
    }

    @Test
    void filterByPrice() throws Exception {
        // Lici's cheapest room is 39k, Sugoi's dearest 99k
        assertThat(slugs("maxPrice=32000")).contains(DEMO, MB68).doesNotContain(LICI);
        assertThat(slugs("minPrice=120000")).contains(LICI, MB68).doesNotContain(DEMO, "sugoi-music-box");
        // group of 5: Musicbox 68 L 4-6 30k and IKA M 4-6 50k in the morning; Lici L 59k; demo's cheapest Family box 60k
        assertThat(slugs("people=5&maxPrice=50000")).contains(MB68, "ika-music-box").doesNotContain(LICI, DEMO);
        search("people=5&sort=price")
                .andExpect(jsonPath("$.items[0].slug").value(MB68))
                .andExpect(jsonPath("$.items[0].priceFrom").value(30000))
                .andExpect(jsonPath("$.items[0].priceConfirmedAt").value("2026-12-15"))
                .andExpect(jsonPath("$.items[1].priceFrom").value(32000));     // MSBox Static Box 4-5
    }

    @Test
    void timeWindowAcrossMidnightUsesOpeningHours() throws Exception {
        List<String> late = slugs("availableOnly=false&date=2026-12-17&from=23:00&to=01:00&size=200");
        assertThat(late).contains(DEMO, SOL).doesNotContain(LICI, "ika-music-box");
    }

    @Test
    void priceFilterUsesRulesOfTheRequestedTime() throws Exception {
        // Friday evening: demo Couple box 60k, Musicbox 68 and MSBox 1-person box 60k (Mon-Fri), Lici S 99k
        List<String> friday = new ArrayList<>(MSBOX);
        friday.addAll(List.of(DEMO, MB68));
        assertThat(slugs("availableOnly=false&date=2026-12-18&from=19:00&to=21:00&maxPrice=60000")).containsExactlyInAnyOrderElementsOf(friday);
        assertThat(slugs("availableOnly=false&date=2026-12-18&from=19:00&to=21:00&maxPrice=55000")).isEmpty();
        // Thursday evening: Couple box 50k
        assertThat(slugs("availableOnly=false&date=2026-12-17&from=19:00&to=21:00&maxPrice=55000")).containsExactly(DEMO);
        // 01:00 Friday still belongs to "Thursday 18:00 - 02:00"; the Friday of the 24-hour venues starts at 00:00
        // (Musicbox 68 S 15k, Lici Hoàng Ngân S 39k)
        assertThat(slugs("availableOnly=false&date=2026-12-18&from=00:30&to=01:30&maxPrice=50000")).containsExactlyInAnyOrder(DEMO, MB68, LICI_HN);
    }

    @Test
    void openNowHandlesOvernightAndAllDay() throws Exception {
        clock.set(LocalDateTime.of(2026, 12, 11, 1, 0));       // 01:00 Friday
        List<String> open = slugs("openNow=true&size=200");
        assertThat(open).contains(DEMO, SOL).doesNotContain(LICI);

        clock.set(LocalDateTime.of(2026, 12, 11, 2, 0));       // demo venue closes exactly at 02:00
        assertThat(slugs("openNow=true&size=200")).doesNotContain(DEMO).contains(SOL);
    }

    @Test
    void openingHourFunctionsMatchRules() {
        long demo = venueId(DEMO);
        assertThat(openAt(demo, "2026-12-10 08:59")).isFalse();
        assertThat(openAt(demo, "2026-12-10 09:00")).isTrue();
        assertThat(openAt(demo, "2026-12-11 01:59")).isTrue();
        assertThat(openAt(demo, "2026-12-11 02:00")).isFalse();
        long lici = venueId(LICI);
        assertThat(openAt(lici, "2026-12-10 23:59")).isTrue();
        assertThat(openAt(lici, "2026-12-11 00:00")).isFalse();
        assertThat(jdbc.sql("SELECT venue_open_during(?, '2026-12-10 22:00', '2026-12-11 03:00')")
                .param(venueId(SOL)).query(Boolean.class).single()).isTrue();
    }

    @Test
    void invalidParametersAreRejected() throws Exception {
        mvc.perform(get("/api/venues").param("lat", "21.03"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.pointComplete").exists());
        mvc.perform(get("/api/venues").param("sort", "id; DROP TABLE venues"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sort").exists());
        mvc.perform(get("/api/venues").param("minPrice", "100000").param("maxPrice", "50000"))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- detail

    @Test
    void detailShowsPriceListWithSource() throws Exception {
        clock.set(LocalDateTime.of(2026, 12, 16, 12, 0));
        mvc.perform(get("/api/venues/" + LICI))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Lici Music Box"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.chain.slug").value("lici"))
                .andExpect(jsonPath("$.chain.activeVenues").value(activeInChain("lici")))
                .andExpect(jsonPath("$.roomTypes[0].rooms").isNumber())
                .andExpect(jsonPath("$.openingHours.length()").value(7))
                .andExpect(jsonPath("$.priceList.origin").value("ADMIN"))
                .andExpect(jsonPath("$.priceList.confirmedAt").value("2026-12-15"))
                .andExpect(jsonPath("$.priceList.stale").value(false))
                .andExpect(jsonPath("$.priceList.source.kind").value("IMAGE"))
                .andExpect(jsonPath("$.priceList.source.url").value("https://www.facebook.com/profile.php?id=61573898308321"))
                .andExpect(jsonPath("$.priceList.groups.length()").value(3))
                .andExpect(jsonPath("$.priceList.groups[0].roomType").value("S"))
                .andExpect(jsonPath("$.priceList.groups[0].rules.length()").value(6));
    }

    @Test
    void priceListBecomesStaleAfter90Days() throws Exception {
        clock.set(LocalDateTime.of(2027, 3, 15, 12, 0));       // exactly 90 days after 15/12/2026
        mvc.perform(get("/api/venues/" + LICI)).andExpect(jsonPath("$.priceList.stale").value(false));
        clock.set(LocalDateTime.of(2027, 3, 16, 12, 0));
        mvc.perform(get("/api/venues/" + LICI)).andExpect(jsonPath("$.priceList.stale").value(true));
    }

    @Test
    void endedEventsAreHidden() throws Exception {
        clock.set(LocalDateTime.of(2026, 11, 1, 12, 0));
        mvc.perform(get("/api/venues/man-mat-music-box-cau-giay"))
                .andExpect(jsonPath("$.events.length()").value(1))
                .andExpect(jsonPath("$.events[0].type").value("PROMOTION"));
        search("q=man mat")
                .andExpect(jsonPath("$.items[?(@.slug == 'man-mat-music-box-cau-giay')].hasActiveEvent", hasItem(true)))
                .andExpect(jsonPath("$.items[?(@.slug == 'man-mat-music-box-cau-giay')].hasPromotion", hasItem(true)));

        clock.set(LocalDateTime.of(2026, 11, 12, 0, 0));       // sau end_date 11/11
        mvc.perform(get("/api/venues/man-mat-music-box-cau-giay"))
                .andExpect(jsonPath("$.events.length()").value(0));
    }

    @Test
    void onlyPromotionsCountAsDeals() throws Exception {
        clock.set(LocalDateTime.of(2026, 12, 10, 12, 0));
        long sol = venueId(SOL);
        long event = jdbc.sql("""
                INSERT INTO events (venue_id, type, title, start_date, end_date)
                VALUES (?, 'TEMP_CLOSED', 'Nghỉ sửa chữa', DATE '2026-12-09', DATE '2026-12-12') RETURNING id
                """).param(sol).query(Long.class).single();
        try {
            search("q=sol")
                    .andExpect(jsonPath("$.items[?(@.slug == '" + SOL + "')].hasActiveEvent", hasItem(true)))
                    .andExpect(jsonPath("$.items[?(@.slug == '" + SOL + "')].hasPromotion", hasItem(false)));
        } finally {
            jdbc.sql("DELETE FROM events WHERE id = ?").param(event).update();
        }
    }

    @Test
    void mapBoundsLimitTheArea() throws Exception {
        // about 1 km around the demo venue (21.0309, 105.7826)
        String box = "south=21.025&north=21.037&west=105.776&east=105.789";
        String body = search(box + "&size=200").andReturn().getResponse().getContentAsString();
        List<String> slugs = JsonPath.read(body, "$.items[*].slug");
        List<Double> lats = JsonPath.read(body, "$.items[*].lat");
        List<Double> lngs = JsonPath.read(body, "$.items[*].lng");
        assertThat(slugs).contains(DEMO).doesNotContain(SOL);
        assertThat(lats).allMatch(lat -> lat >= 21.025 && lat <= 21.037);
        assertThat(lngs).allMatch(lng -> lng >= 105.776 && lng <= 105.789);

        mvc.perform(get("/api/venues?south=21.037&north=21.025&west=105.776&east=105.789"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/venues?south=21.025&north=21.037&west=105.776"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/venues?" + box + "&lat=21.03&lng=105.78"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ownerFlagIsInSearchResults() throws Exception {
        String body = search("size=200").andReturn().getResponse().getContentAsString();
        List<Boolean> owned = JsonPath.read(body, "$.items[*].hasOwner");
        long withOwner = jdbc.sql("SELECT count(*) FROM venues WHERE status = 'ACTIVE' AND owner_id IS NOT NULL")
                .query(Long.class).single();
        assertThat(owned.stream().filter(Boolean::booleanValue).count()).isEqualTo(withOwner);
    }

    @Test
    void mergedHiddenAndClosedVenues() throws Exception {
        mvc.perform(get("/api/venues/man-mat-station-cs2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MERGED"))
                .andExpect(jsonPath("$.redirectTo").value("man-mat-station-music-box"));
        mvc.perform(get("/api/venues/" + HIDDEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("VENUE_NOT_FOUND"));
        mvc.perform(get("/api/venues/khong-ton-tai")).andExpect(status().isNotFound());

        String closed = jdbc.sql("SELECT slug FROM venues WHERE status = 'CLOSED' LIMIT 1").query(String.class).single();
        mvc.perform(get("/api/venues/" + closed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.openNow").value(false));
    }

    @Test
    void chainListsItsActiveVenues() throws Exception {
        String body = mvc.perform(get("/api/chains/lici"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").exists())
                .andReturn().getResponse().getContentAsString();
        List<String> chains = JsonPath.read(body, "$.venues[*].chain.slug");
        assertThat(chains).hasSizeGreaterThan(1).allMatch("lici"::equals);
        long closed = jdbc.sql("""
                SELECT count(*) FROM venues v JOIN chains c ON c.id = v.chain_id
                WHERE c.slug = 'lici' AND v.status = 'CLOSED'
                """).query(Long.class).single();
        assertThat(((Number) JsonPath.read(body, "$.closedVenues")).longValue()).isEqualTo(closed);
        mvc.perform(get("/api/chains/khong-ton-tai")).andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions search(String query) throws Exception {
        return mvc.perform(get("/api/venues?" + query)).andExpect(status().isOk());
    }

    private List<String> slugs(String query) throws Exception {
        String body = search(query).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.items[*].slug");
    }

    private long activeInChain(String chainSlug) {
        return jdbc.sql("""
                SELECT count(*) FROM venues v JOIN chains c ON c.id = v.chain_id
                WHERE c.slug = ? AND v.status = 'ACTIVE'
                """).param(chainSlug).query(Long.class).single();
    }

    private long venueId(String slug) {
        return jdbc.sql("SELECT id FROM venues WHERE slug = ?").param(slug).query(Long.class).single();
    }

    private boolean openAt(long venueId, String localTime) {
        return jdbc.sql("SELECT venue_open_at(?, CAST(? AS timestamp))")
                .params(venueId, localTime).query(Boolean.class).single();
    }
}
