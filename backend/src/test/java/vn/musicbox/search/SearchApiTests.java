package vn.musicbox.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import vn.musicbox.ApiIntegrationTest;
import vn.musicbox.MutableClock;
import vn.musicbox.llm.LlmResults.SearchIntentResult;
import vn.musicbox.search.service.SearchIntentService;
import vn.musicbox.worker.FakeLlmGateway;

/** GET /api/search/parse with the seeds and a fake model (timeout 300 ms in tests). */
@ApiIntegrationTest
class SearchApiTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    FakeLlmGateway llm;

    @Autowired
    SearchIntentService intents;

    @Autowired
    MutableClock clock;

    @BeforeEach
    void setUp() {
        clock.set(LocalDateTime.of(2026, 12, 10, 10, 0));
        llm.reset();
        intents.reset();
    }

    @AfterEach
    void tearDown() {
        clock.reset();
        llm.reset();
    }

    private ResultActions parse(String text) throws Exception {
        return mvc.perform(get("/api/search/parse").param("text", text));
    }

    private ResultActions typing(String text) throws Exception {
        return mvc.perform(get("/api/search/parse").param("text", text).param("ai", "false"));
    }

    @Test
    void doneWhenSentenceFindsVenues() throws Exception {
        String body = parse("6 người dưới 200k ở Cầu Giấy")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.method").value("RULES"))
                .andExpect(jsonPath("$.filters.people").value(6))
                .andExpect(jsonPath("$.filters.maxPrice").value(200000))
                .andExpect(jsonPath("$.filters.ward").value("Cầu Giấy"))
                .andExpect(jsonPath("$.understood[0].label").value("6 người"))
                .andExpect(jsonPath("$.understood[0].keys[0]").value("people"))
                .andReturn().getResponse().getContentAsString();
        assertThat(llm.calls).isEmpty();
        mvc.perform(get("/api/venues")
                .param("people", JsonPath.read(body, "$.filters.people").toString())
                .param("maxPrice", JsonPath.read(body, "$.filters.maxPrice").toString())
                .param("ward", (String) JsonPath.read(body, "$.filters.ward")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(greaterThan(0)));
    }

    @Test
    void venueNameIsAKeywordSearchWithoutModel() throws Exception {
        parse("Si Mê").andExpect(jsonPath("$.method").value("KEYWORD"))
                .andExpect(jsonPath("$.filters.q").value("Si Mê"));
        assertThat(llm.calls).isEmpty();
    }

    @Test
    void modelFillsWhatRulesMissAndIsChecked() throws Exception {
        llm.search = s -> new SearchIntentResult("Phường Nghĩa Đô", 50, -5, 150000, "2026-12-12", "19:45", null,
                null, null, "cheapest", "Si Mê");
        parse("chỗ nào yên tĩnh cho 4 người hát ở gần công viên nghĩa đô thứ 7 tầm 8 giờ kém 15")
                .andExpect(jsonPath("$.method").value("AI"))
                .andExpect(jsonPath("$.filters.people").value(4))          // rules win
                .andExpect(jsonPath("$.filters.ward").value("Nghĩa Đô"))   // matched rules or canonicalized
                .andExpect(jsonPath("$.filters.minPrice").doesNotExist()) // negative price dropped
                .andExpect(jsonPath("$.filters.maxPrice").value(150000))
                .andExpect(jsonPath("$.filters.sort").doesNotExist())     // not in the allow list
                .andExpect(jsonPath("$.filters.q").value("Si Mê"));
    }

    @Test
    void unknownWardFromModelIsDropped() throws Exception {
        llm.search = s -> new SearchIntentResult("Quận Ba Đình Mới", null, null, null, null, null, null, null,
                null, null, null);
        parse("quán xịn view đẹp có máy chiếu 4k")
                .andExpect(jsonPath("$.method").value("KEYWORD"))
                .andExpect(jsonPath("$.filters.ward").doesNotExist());
    }

    @Test
    void slowModelFallsBackToKeywords() throws Exception {
        llm.search = s -> {
            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return new SearchIntentResult("Cầu Giấy", null, null, null, null, null, null, null, null, null, null);
        };
        long t = System.nanoTime();
        parse("6 người phòng có view hồ")
                .andExpect(jsonPath("$.method").value("KEYWORD"))
                .andExpect(jsonPath("$.filters.people").value(6))
                .andExpect(jsonPath("$.filters.q").value("view ho"));
        assertThat((System.nanoTime() - t) / 1_000_000).isLessThan(1500);
    }

    @Test
    void cachedAndRateLimited() throws Exception {
        llm.search = s -> new SearchIntentResult(null, 3, null, null, null, null, null, null, null, null, null);
        parse("phòng ấm cúng cho nhóm nhỏ").andExpect(jsonPath("$.method").value("AI"));
        parse("Phòng ấm cúng cho nhóm nhỏ").andExpect(jsonPath("$.method").value("AI"));
        assertThat(llm.calls).hasSize(1);

        for (int i = 0; i < 25; i++) {
            parse("phòng số " + i + " có máy chiếu");
        }
        assertThat(llm.calls).hasSize(20);          // 1 + 19 more, then keywords only
        parse("phòng có ban công đẹp").andExpect(jsonPath("$.method").value("KEYWORD"));
    }

    @Test
    void rulesOnlyWhileTyping() throws Exception {
        llm.search = s -> new SearchIntentResult(null, 3, null, null, null, null, null, null, null, null, null);
        for (int i = 0; i < 25; i++) {
            typing("phòng ấm cúng cho nhóm nhỏ " + i).andExpect(jsonPath("$.partial").value(true));
        }
        assertThat(llm.calls).isEmpty();
        typing("6 người dưới 200k ở Cầu Giấy").andExpect(jsonPath("$.method").value("RULES"))
                .andExpect(jsonPath("$.partial").value(false));
        typing("Si Mê").andExpect(jsonPath("$.filters.q").value("Si Mê")).andExpect(jsonPath("$.partial").value(false));

        // typing used none of the model's quota; once the model has answered, typing gets that answer
        parse("phòng ấm cúng cho nhóm nhỏ").andExpect(jsonPath("$.method").value("AI"));
        typing("phòng ấm cúng cho nhóm nhỏ").andExpect(jsonPath("$.method").value("AI"))
                .andExpect(jsonPath("$.partial").value(false));
        assertThat(llm.calls).hasSize(1);
    }

    @Test
    void validation() throws Exception {
        parse(" ").andExpect(status().isBadRequest());
        parse("a".repeat(201)).andExpect(status().isBadRequest());
    }
}
