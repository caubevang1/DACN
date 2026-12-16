package vn.musicbox.venue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import vn.musicbox.ApiIntegrationTest;

/** Non-functional requirement: search and nearby queries under 500 ms on seed data. Full HTTP round trip (MockMvc) after a warm-up; slowest of 5 runs. */
@ApiIntegrationTest
class SearchPerformanceTests {

    private static final long LIMIT_MS = 500;

    private static final List<String> QUERIES = List.of(
            "/api/venues?size=200",
            "/api/venues?lat=21.0309&lng=105.7826&radiusKm=3",
            "/api/venues?lat=21.0309&lng=105.7826&radiusKm=20&sort=price",
            "/api/venues?q=man mat",
            "/api/venues?people=5&maxPrice=120000&date=" + java.time.LocalDate.now(vn.musicbox.MutableClock.ZONE)
                    .plusDays(2) + "&from=19:00&to=23:00",
            "/api/venues?openNow=true&size=200",
            "/api/venues/lici-music-box");

    @Autowired
    MockMvc mvc;

    @Test
    void mainSearchQueriesAnswerWithin500ms() throws Exception {
        for (String q : QUERIES) {
            mvc.perform(get(q)).andExpect(status().isOk());        // warm-up
            long worst = 0;
            for (int i = 0; i < 5; i++) {
                long start = System.nanoTime();
                mvc.perform(get(q)).andExpect(status().isOk());
                worst = Math.max(worst, (System.nanoTime() - start) / 1_000_000);
            }
            assertThat(worst).as("thời gian chậm nhất của %s (ms)", q).isLessThan(LIMIT_MS);
        }
    }
}
