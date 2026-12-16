package vn.musicbox.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import vn.musicbox.ApiIntegrationTest;
import vn.musicbox.InMemoryFileStorage;
import vn.musicbox.MutableClock;

/** API server: source intake, proposal review, 30-day rule, job admin. */
@ApiIntegrationTest
class PipelineApiTests {

    private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13 };

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    InMemoryFileStorage storage;

    @Autowired
    MutableClock clock;

    private String admin;
    /** Venues/sources created by a test, deleted afterwards because API test classes share the database. */
    private final List<Long> venues = new ArrayList<>();
    private final List<Long> sources = new ArrayList<>();

    @BeforeEach
    void login() throws Exception {
        clock.set(LocalDateTime.of(2026, 12, 10, 10, 0));
        admin = token("admin@example.com");
    }

    @AfterEach
    void cleanUp() {
        clock.reset();
        if (!venues.isEmpty()) {
            String ids = venues.stream().map(String::valueOf).collect(Collectors.joining(","));
            sources.addAll(jdbc.sql("SELECT id FROM sources WHERE venue_id IN (" + ids + ")").query(Long.class).list());
            // price lists first (price_rules -> room_types does not cascade), then venues: events and proposals cascade
            jdbc.sql("DELETE FROM price_lists WHERE venue_id IN (" + ids + ")").update();
            jdbc.sql("DELETE FROM venues WHERE id IN (" + ids + ")").update();
        }
        if (!sources.isEmpty()) {
            jdbc.sql("DELETE FROM sources WHERE id IN ("
                    + sources.stream().map(String::valueOf).collect(Collectors.joining(",")) + ")").update();
        }
        venues.clear();
        sources.clear();
    }

    // ---------------------------------------------------------------- source intake

    @Test
    void uploadedImageIsStoredWithSourceAndJobInOneGo() throws Exception {
        TestVenue v = venue("ADMIN", LocalDate.of(2026, 10, 1));
        String res = mvc.perform(auth(multipart("/api/admin/sources/image")
                        .file(new MockMultipartFile("file", "bang-gia.png", "image/png", PNG))
                        .param("venueId", String.valueOf(v.id))
                        .param("url", "https://www.facebook.com/quanthu/photos/1")
                        .param("postedOn", "2026-12-05")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long sourceId = ((Number) JsonPath.read(res, "$.sourceId")).longValue();
        sources.add(sourceId);
        long jobId = ((Number) JsonPath.read(res, "$.jobId")).longValue();

        Map<String, Object> source = jdbc.sql("SELECT kind, channel, file_key, posted_at::date AS posted FROM sources WHERE id = ?")
                .param(sourceId).query().singleRow();
        assertThat(source.get("kind")).isEqualTo("IMAGE");
        assertThat(source.get("posted").toString()).isEqualTo("2026-12-05");
        assertThat(storage.contains((String) source.get("file_key"))).isTrue();
        assertThat(jdbc.sql("SELECT type || ' ' || status || ' ' || (payload ->> 'sourceId') FROM jobs WHERE id = ?")
                .param(jobId).query(String.class).single()).isEqualTo("extract_price PENDING " + sourceId);
        assertThat(auditCount("SOURCE_CREATED", sourceId)).isEqualTo(1);

        mvc.perform(auth(get("/api/admin/sources?venueId=" + v.id)))
                .andExpect(jsonPath("$.items[0].id").value(sourceId))
                .andExpect(jsonPath("$.items[0].jobStatus").value("PENDING"))
                .andExpect(jsonPath("$.items[0].venueName").value(v.name));
        mvc.perform(auth(get("/api/admin/sources/" + sourceId + "/file")))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(PNG));
    }

    @Test
    void uploadRejectsNonImagesAndNonAdmins() throws Exception {
        TestVenue v = venue("ADMIN", LocalDate.of(2026, 10, 1));
        long before = jdbc.sql("SELECT count(*) FROM sources").query(Long.class).single();
        mvc.perform(auth(multipart("/api/admin/sources/image")
                        .file(new MockMultipartFile("file", "gia.png", "image/png", "<svg/>".getBytes()))
                        .param("venueId", String.valueOf(v.id))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGE_TYPE"));
        mvc.perform(auth(multipart("/api/admin/sources/post").param("venueId", String.valueOf(v.id)).param("text", " ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("POST_EMPTY"));
        assertThat(jdbc.sql("SELECT count(*) FROM sources").query(Long.class).single()).isEqualTo(before);

        mvc.perform(multipart("/api/admin/sources/post").param("venueId", String.valueOf(v.id)).param("text", "x")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("khach@example.com")))
                .andExpect(status().isForbidden());
        mvc.perform(auth(multipart("/api/admin/sources/post").param("venueId", String.valueOf(v.id))
                        .param("text", "Giảm 20% cuối tuần").param("postedOn", "2026-12-09")))
                .andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- price list approval

    @Test
    void approvingPriceListReplacesActiveListAndShowsOnVenuePage() throws Exception {
        TestVenue v = venue("ADMIN", LocalDate.of(2026, 10, 1));
        long source = source(v.id, "IMAGE", null, "2026-12-05T21:00:00+07:00");
        long proposal = proposal(v.id, source, "PRICE_LIST", priceContent(60000), 1, 0.8);

        mvc.perform(auth(get("/api/admin/proposals/" + proposal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venue.dataVersion").value(1))
                .andExpect(jsonPath("$.current.rules", hasSize(1)))
                .andExpect(jsonPath("$.current.rules[0].pricePerHour").value(40000))
                .andExpect(jsonPath("$.content.rules", hasSize(2)))
                .andExpect(jsonPath("$.problems", hasSize(0)))
                .andExpect(jsonPath("$.guard").doesNotExist())
                .andExpect(jsonPath("$.stale").value(false))
                .andExpect(jsonPath("$.source.kind").value("IMAGE"));

        mvc.perform(auth(json(post("/api/admin/proposals/" + proposal + "/approve"), "{\"venueVersion\": 1}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        Map<String, Object> list = jdbc.sql("""
                SELECT id, origin, source_id, confirmed_at::text AS confirmed FROM price_lists
                WHERE venue_id = ? AND status = 'ACTIVE'""").param(v.id).query().singleRow();
        assertThat(list.get("origin")).isEqualTo("AI");
        assertThat(((Number) list.get("source_id")).longValue()).isEqualTo(source);
        assertThat(list.get("confirmed")).isEqualTo("2026-12-05");    // source posted date
        assertThat(jdbc.sql("SELECT status FROM price_lists WHERE id = ?").param(v.priceListId).query(String.class)
                .single()).isEqualTo("SUPERSEDED");
        assertThat(dataVersion(v.id)).isEqualTo(2);
        assertThat(jdbc.sql("SELECT max_capacity FROM room_types WHERE venue_id = ? AND name = 'Phòng lớn'")
                .param(v.id).query(Integer.class).single()).isEqualTo(10);
        assertThat(jdbc.sql("SELECT reviewer_id IS NOT NULL FROM proposals WHERE id = ?").param(proposal)
                .query(Boolean.class).single()).isTrue();
        assertThat(auditCount("PROPOSAL_APPROVED", proposal)).isEqualTo(1);

        mvc.perform(get("/api/venues/" + v.slug))
                .andExpect(jsonPath("$.priceList.id").value(((Number) list.get("id")).longValue()))
                .andExpect(jsonPath("$.priceList.origin").value("AI"))
                .andExpect(jsonPath("$.priceList.source.kind").value("IMAGE"))
                .andExpect(jsonPath("$.priceList.groups[*].roomType", hasItem("Phòng lớn")))
                .andExpect(jsonPath("$.priceList.groups[?(@.roomType == 'Phòng nhỏ')].rules[0].pricePerHour")
                        .value(60000));

        mvc.perform(auth(json(post("/api/admin/proposals/" + proposal + "/approve"), "{\"venueVersion\": 2}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_ALREADY_REVIEWED"));
    }

    @Test
    void editedContentIsCheckedAgainBeforeApproval() throws Exception {
        TestVenue v = venue("ADMIN", LocalDate.of(2026, 10, 1));
        long proposal = proposal(v.id, null, "PRICE_LIST", priceContent(60000), 1, 0.6);
        String overlapping = """
                {"venueVersion": 1, "content": {"roomTypes": [{"name": "Phòng nhỏ"}], "rules": [
                  {"roomType": "Phòng nhỏ", "days": [1,2,3,4,5,6,7], "start": "09:00", "end": "18:00", "pricePerHour": 50000},
                  {"roomType": "Phòng nhỏ", "days": [6], "start": "17:00", "end": "22:00", "pricePerHour": 70000}]}}""";
        mvc.perform(auth(json(post("/api/admin/proposals/" + proposal + "/approve"), overlapping)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRICE_DRAFT_INVALID"))
                .andExpect(jsonPath("$.problems[0]", containsString("chồng")));
        assertThat(dataVersion(v.id)).isEqualTo(1);

        String fixed = """
                {"venueVersion": 1, "content": {"roomTypes": [{"name": "Phòng nhỏ"}], "rules": [
                  {"roomType": "Phòng nhỏ", "days": [1,2,3,4,5,6,7], "start": "09:00", "end": "18:00", "pricePerHour": 55000}]}}""";
        mvc.perform(auth(json(post("/api/admin/proposals/" + proposal + "/approve"), fixed)))
                .andExpect(status().isOk());
        assertThat(jdbc.sql("""
                SELECT r.price_per_hour FROM price_rules r JOIN price_lists l ON l.id = r.price_list_id
                WHERE l.venue_id = ? AND l.status = 'ACTIVE'""").param(v.id).query(Integer.class).single())
                .isEqualTo(55000);
        assertThat(jdbc.sql("""
                SELECT after ->> 'edited' FROM audit_log WHERE action = 'PROPOSAL_APPROVED' AND entity_id = ?""")
                .param(proposal).query(String.class).single()).isEqualTo("true");
    }

    @Test
    void outdatedVenueVersionAndRejectionNotes() throws Exception {
        TestVenue v = venue("ADMIN", LocalDate.of(2026, 10, 1));
        long proposal = proposal(v.id, null, "PRICE_LIST", priceContent(60000), 1, 0.6);
        mvc.perform(auth(json(post("/api/admin/proposals/" + proposal + "/approve"), "{\"venueVersion\": 7}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VENUE_VERSION_CONFLICT"));

        mvc.perform(auth(json(post("/api/admin/proposals/" + proposal + "/reject"), "{\"note\": \" \"}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.note").exists());
        mvc.perform(auth(json(post("/api/admin/proposals/" + proposal + "/reject"), "{\"note\": \"Ảnh cũ năm 2024\"}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        assertThat(jdbc.sql("SELECT review_note FROM proposals WHERE id = ?").param(proposal).query(String.class)
                .single()).isEqualTo("Ảnh cũ năm 2024");
        assertThat(dataVersion(v.id)).isEqualTo(1);
    }

    // ---------------------------------------------------------------- 30-day rule

    @Test
    void recentOwnerPricesAreProtectedExceptNewerOfficialPosts() throws Exception {
        TestVenue v = venue("OWNER", LocalDate.of(2026, 12, 1));
        jdbc.sql("INSERT INTO venue_pages (venue_id, page_url) VALUES (?, ?)")
                .params(v.id, "https://www.facebook.com/" + v.slug).update();

        // uploaded image, not from the official fanpage: auto-rejected
        long image = proposal(v.id, source(v.id, "IMAGE", null, "2026-12-08T09:00:00+07:00"), "PRICE_LIST",
                priceContent(60000), 1, 0.9);
        mvc.perform(auth(get("/api/admin/proposals/" + image)))
                .andExpect(jsonPath("$.guard", containsString("01/12/2026")));
        mvc.perform(auth(json(post("/api/admin/proposals/" + image + "/approve"), "{\"venueVersion\": 1}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_AUTO_REJECTED"));
        assertThat(jdbc.sql("SELECT status || ' ' || review_note FROM proposals WHERE id = ?").param(image)
                .query(String.class).single()).startsWith("REJECTED Chủ quán đã cập nhật bảng giá ngày 01/12/2026");

        // official fanpage post older than the owner's update: still rejected
        long older = proposal(v.id, source(v.id, "POST", "https://m.facebook.com/" + v.slug + "/posts/1",
                "2026-11-28T09:00:00+07:00"), "PRICE_LIST", priceContent(61000), 1, 0.9);
        mvc.perform(auth(json(post("/api/admin/proposals/" + older + "/approve"), "{\"venueVersion\": 1}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("không mới hơn")));

        // newer official fanpage post: may overwrite
        long newer = proposal(v.id, source(v.id, "POST", "https://www.facebook.com/" + v.slug + "/posts/2",
                "2026-12-08T09:00:00+07:00"), "PRICE_LIST", priceContent(62000), 1, 0.9);
        mvc.perform(auth(get("/api/admin/proposals/" + newer)))
                .andExpect(jsonPath("$.source.officialFanpage").value(true))
                .andExpect(jsonPath("$.guard").doesNotExist());
        mvc.perform(auth(json(post("/api/admin/proposals/" + newer + "/approve"), "{\"venueVersion\": 1}")))
                .andExpect(status().isOk());
        assertThat(jdbc.sql("SELECT origin FROM price_lists WHERE venue_id = ? AND status = 'ACTIVE'").param(v.id)
                .query(String.class).single()).isEqualTo("AI");
    }

    @Test
    void scheduledOwnerPriceIsComparedAndProtectedOnItsEffectiveDay() throws Exception {
        TestVenue v = venue("ADMIN", LocalDate.of(2026, 10, 1));
        long scheduled = jdbc.sql("""
                INSERT INTO price_lists (venue_id, origin, status, effective_from, confirmed_at)
                VALUES (?, 'OWNER', 'SCHEDULED', '2026-12-20', '2026-12-09') RETURNING id
                """).param(v.id).query(Long.class).single();
        jdbc.sql("""
                INSERT INTO price_rules (price_list_id, room_type_id, day_group, start_time, end_time, price_per_hour)
                SELECT ?, id, '{1,2,3,4,5,6,7}', '09:00', '23:00', 75000 FROM room_types WHERE venue_id = ?
                """).params(scheduled, v.id).update();
        String proposed = priceContent(60000).replace("\"effectiveFrom\": null", "\"effectiveFrom\": \"2026-12-20\"");
        long id = proposal(v.id, null, "PRICE_LIST", proposed, 1, 0.9);
        mvc.perform(auth(get("/api/admin/proposals/" + id)))
                .andExpect(jsonPath("$.current.rules[0].pricePerHour").value(75000))
                .andExpect(jsonPath("$.guard", containsString("09/12/2026")));
        mvc.perform(auth(json(post("/api/admin/proposals/" + id + "/approve"), "{\"venueVersion\": 1}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_AUTO_REJECTED"));
        assertThat(jdbc.sql("SELECT price_list_on(?, DATE '2026-12-20')").param(v.id)
                .query(Long.class).single()).isEqualTo(scheduled);
    }

    @Test
    void ownerPricesOlderThan30DaysCanBeReplaced() throws Exception {
        TestVenue v = venue("OWNER_CONFIRMED", LocalDate.of(2026, 11, 1));
        long p = proposal(v.id, source(v.id, "IMAGE", null, null), "PRICE_LIST", priceContent(60000), 1, 0.9);
        mvc.perform(auth(json(post("/api/admin/proposals/" + p + "/approve"), "{\"venueVersion\": 1}")))
                .andExpect(status().isOk());
        // source without a posted date: confirmed on the approval date
        assertThat(jdbc.sql("SELECT confirmed_at::text FROM price_lists WHERE venue_id = ? AND status = 'ACTIVE'")
                .param(v.id).query(String.class).single()).isEqualTo("2026-12-10");
    }

    // ---------------------------------------------------------------- events, address, merge

    @Test
    void approvingEventAddressAndMerge() throws Exception {
        TestVenue v = venue("ADMIN", LocalDate.of(2026, 10, 1));
        long event = proposal(v.id, source(v.id, "POST", "https://facebook.com/x/posts/9", "2026-12-09T08:00:00+07:00"),
                "EVENT", """
                {"type": "PROMOTION", "title": "Giảm 30% khung sáng", "conditions": "9h - 12h",
                 "startDate": "2026-12-09", "endDate": "2027-01-08", "endGuessed": true}""", 1, 0.8);
        mvc.perform(auth(json(post("/api/admin/proposals/" + event + "/approve"), "{\"venueVersion\": 1}")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/venues/" + v.slug))
                .andExpect(jsonPath("$.events[0].title").value("Giảm 30% khung sáng"))
                .andExpect(jsonPath("$.events[0].endGuessed").value(true))
                .andExpect(jsonPath("$.events[0].sourceUrl").value("https://facebook.com/x/posts/9"));

        long address = proposal(v.id, null, "ADDRESS", """
                {"address": "12 Ngõ 34 Trần Thái Tông, Phường Dịch Vọng, Hà Nội", "lat": 21.0336, "lng": 105.788,
                 "wardMatched": true}""", 2, 0.85);
        mvc.perform(auth(get("/api/admin/proposals/" + address)))
                .andExpect(jsonPath("$.current.lat").value(21.02));
        mvc.perform(auth(json(post("/api/admin/proposals/" + address + "/approve"), "{\"venueVersion\": 2}")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/venues/" + v.slug))
                .andExpect(jsonPath("$.address").value("12 Ngõ 34 Trần Thái Tông, Phường Dịch Vọng, Hà Nội"))
                .andExpect(jsonPath("$.lat").value(21.0336));

        TestVenue dup = venue("ADMIN", LocalDate.of(2026, 10, 1));
        long merge = proposal(v.id, null, "MERGE", """
                {"keepId": %d, "keepName": "%s", "mergeId": %d, "mergeName": "%s", "reason": "Trùng"}"""
                .formatted(v.id, v.name, dup.id, dup.name), 3, 0.9);
        mvc.perform(auth(get("/api/admin/proposals/" + merge)))
                .andExpect(jsonPath("$.current.merge.slug").value(dup.slug));
        mvc.perform(auth(json(post("/api/admin/proposals/" + merge + "/approve"), "{\"venueVersion\": 3}")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/venues/" + dup.slug))
                .andExpect(jsonPath("$.status").value("MERGED"))
                .andExpect(jsonPath("$.redirectTo").value(v.slug));
    }

    @Test
    void queueIsSortedByConfidenceAndCountsPending() throws Exception {
        TestVenue v = venue("ADMIN", LocalDate.of(2026, 10, 1));
        long low = proposal(v.id, null, "EVENT", event("Thấp"), 1, 0.11);
        long high = proposal(v.id, null, "EVENT", event("Cao"), 1, 0.99);
        String body = mvc.perform(auth(get("/api/admin/proposals?type=EVENT&size=200")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pending.EVENT").isNumber())
                .andReturn().getResponse().getContentAsString();
        List<Integer> ids = JsonPath.read(body, "$.items[*].id");
        assertThat(ids.indexOf((int) high)).isLessThan(ids.indexOf((int) low));
        mvc.perform(auth(get("/api/admin/proposals?status=BOGUS"))).andExpect(status().isBadRequest());

        long newest = proposal(v.id, null, "EVENT", event("Mới nhất"), 1, 0.5);
        mvc.perform(auth(get("/api/admin/proposals?type=EVENT&sort=newest")))
                .andExpect(jsonPath("$.items[0].id").value(newest));
        mvc.perform(auth(get("/api/admin/proposals?sort=random"))).andExpect(status().isBadRequest());
    }

    @Test
    void detailNamesTheJobThatMadeTheProposal() throws Exception {
        TestVenue v = venue("ADMIN", LocalDate.of(2026, 10, 1));
        long job = jdbc.sql("INSERT INTO jobs (type, status) VALUES ('read_post', 'DONE') RETURNING id")
                .query(Long.class).single();
        long p = proposal(v.id, null, "EVENT", event("Có tác vụ"), 1, 0.8);
        jdbc.sql("UPDATE proposals SET job_id = ? WHERE id = ?").params(job, p).update();
        mvc.perform(auth(get("/api/admin/proposals/" + p))).andExpect(jsonPath("$.jobId").value(job));
    }

    @Test
    void summaryCountsWhatWaitsForAnAdmin() throws Exception {
        long proposals = jdbc.sql("SELECT count(*) FROM proposals WHERE status = 'PENDING'").query(Long.class).single();
        long failed = jdbc.sql("SELECT count(*) FROM jobs WHERE status = 'FAILED'").query(Long.class).single();
        mvc.perform(auth(get("/api/admin/summary")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposals").value(proposals))
                .andExpect(jsonPath("$.failedJobs").value(failed))
                .andExpect(jsonPath("$.claims").isNumber())
                .andExpect(jsonPath("$.removals").isNumber());
        mvc.perform(get("/api/admin/summary")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- jobs

    @Test
    void failedJobsCanBeRetriedAndPipelineJobsTriggered() throws Exception {
        long failed = jdbc.sql("""
                INSERT INTO jobs (type, status, attempts, last_error) VALUES ('read_post', 'FAILED', 4, 'Gemini 503')
                RETURNING id""").query(Long.class).single();
        mvc.perform(auth(get("/api/admin/jobs?status=FAILED")))
                .andExpect(jsonPath("$.items[*].id", hasItem((int) failed)))
                .andExpect(jsonPath("$.counts.failed").isNumber());

        // "done in the last 24 hours" counts by finish time, not by creation
        long recentBefore = jdbc.sql("SELECT count(*) FROM jobs WHERE status = 'DONE' AND finished_at >= ?")
                .param(clock.instant().atOffset(java.time.ZoneOffset.UTC).minusHours(24)).query(Long.class).single();
        jdbc.sql("INSERT INTO jobs (type, status, finished_at) VALUES ('read_post', 'DONE', ?), ('read_post', 'DONE', ?)")
                .param(clock.instant().atOffset(java.time.ZoneOffset.UTC).minusHours(2))
                .param(clock.instant().atOffset(java.time.ZoneOffset.UTC).minusHours(30))
                .update();
        mvc.perform(auth(get("/api/admin/jobs")))
                .andExpect(jsonPath("$.counts.doneLast24h").value(recentBefore + 1));
        mvc.perform(auth(post("/api/admin/jobs/" + failed + "/retry"))).andExpect(status().isNoContent());
        assertThat(jdbc.sql("SELECT status || ' ' || attempts FROM jobs WHERE id = ?").param(failed)
                .query(String.class).single()).isEqualTo("PENDING 0");
        mvc.perform(auth(post("/api/admin/jobs/" + failed + "/retry")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("JOB_NOT_FAILED"));

        // every failed job at once
        List<Long> many = List.of(1, 2).stream().map(i -> jdbc.sql("""
                INSERT INTO jobs (type, status, attempts, last_error) VALUES ('read_post', 'FAILED', 4, 'Gemini 503')
                RETURNING id""").query(Long.class).single()).toList();
        String retried = mvc.perform(auth(post("/api/admin/jobs/retry-failed")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(retried, "$.retried")).isGreaterThanOrEqualTo(2);
        assertThat(jdbc.sql("SELECT count(*) FROM jobs WHERE id IN (?, ?) AND status = 'PENDING'")
                .params(many.get(0), many.get(1)).query(Long.class).single()).isEqualTo(2);
        assertThat(jdbc.sql("SELECT count(*) FROM jobs WHERE status = 'FAILED'").query(Long.class).single()).isZero();

        TestVenue v = venue("ADMIN", LocalDate.of(2026, 10, 1));
        String queued = mvc.perform(auth(post("/api/admin/venues/" + v.id + "/geocode")))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        mvc.perform(auth(get("/api/admin/jobs?status=OPEN")))
                .andExpect(jsonPath("$.items[*].id", hasItem((Integer) JsonPath.read(queued, "$.jobId"))))
                .andExpect(jsonPath("$.items[?(@.id == " + JsonPath.read(queued, "$.jobId") + ")].venueName").value(v.name));
        mvc.perform(auth(post("/api/admin/venues/" + v.id + "/geocode")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("JOB_ALREADY_QUEUED"));
        jdbc.sql("DELETE FROM jobs WHERE type = 'scan_duplicates'").update();
        mvc.perform(auth(post("/api/admin/venues/scan-duplicates"))).andExpect(status().isAccepted());
        mvc.perform(auth(post("/api/admin/venues/scan-duplicates"))).andExpect(status().isConflict());
        jdbc.sql("DELETE FROM jobs WHERE id = ? OR type IN ('scan_duplicates', 'geocode_venue')").param(failed).update();
    }

    @Test
    void geocodeMissingQueuesVenuesWithoutCoordinates() throws Exception {
        jdbc.sql("DELETE FROM jobs WHERE type = 'geocode_venue'").update();
        TestVenue missing = venue("ADMIN", LocalDate.of(2026, 10, 1));
        TestVenue noAddress = venue("ADMIN", LocalDate.of(2026, 10, 1));
        TestVenue awaitingReview = venue("ADMIN", LocalDate.of(2026, 10, 1));
        TestVenue merged = venue("ADMIN", LocalDate.of(2026, 10, 1));
        TestVenue located = venue("ADMIN", LocalDate.of(2026, 10, 1));
        jdbc.sql("UPDATE venues SET location = NULL WHERE id IN (?, ?, ?, ?)")
                .params(missing.id, noAddress.id, awaitingReview.id, merged.id).update();
        jdbc.sql("UPDATE venues SET address_raw = '  ' WHERE id = ?").param(noAddress.id).update();
        jdbc.sql("UPDATE venues SET status = 'MERGED', merged_into_id = ? WHERE id = ?").params(located.id, merged.id).update();
        proposal(awaitingReview.id, null, "ADDRESS", "{\"address\": \"1 Phố Thử, Hà Nội\"}", 1, 0.8);

        String res = mvc.perform(auth(post("/api/admin/venues/geocode-missing")))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        int queued = JsonPath.read(res, "$.queued");
        assertThat(queued).isPositive().isEqualTo((Integer) JsonPath.read(res, "$.venues"));
        List<Long> queuedVenues = jdbc.sql("""
                SELECT (payload ->> 'venueId')::bigint FROM jobs WHERE type = 'geocode_venue' AND status = 'PENDING'""")
                .query(Long.class).list();
        assertThat(queuedVenues).hasSize(queued).contains(missing.id)
                .doesNotContain(noAddress.id, awaitingReview.id, merged.id, located.id);

        // already queued: nothing new
        mvc.perform(auth(post("/api/admin/venues/geocode-missing")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.queued").value(0));
        mvc.perform(post("/api/admin/venues/geocode-missing")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("khach@example.com")))
                .andExpect(status().isForbidden());
        jdbc.sql("DELETE FROM jobs WHERE type = 'geocode_venue'").update();
    }

    @Test
    void selectedJobsAreRetriedAndSelectedVenuesGeocoded() throws Exception {
        jdbc.sql("DELETE FROM jobs WHERE type = 'geocode_venue'").update();
        long failed = jdbc.sql("""
                INSERT INTO jobs (type, status, attempts, last_error) VALUES ('read_post', 'FAILED', 4, 'Gemini 503')
                RETURNING id""").query(Long.class).single();
        long done = jdbc.sql("INSERT INTO jobs (type, status) VALUES ('read_post', 'DONE') RETURNING id")
                .query(Long.class).single();
        mvc.perform(auth(json(post("/api/admin/jobs/bulk-retry"), "{\"ids\": [%d, %d]}".formatted(failed, done))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(1))
                .andExpect(jsonPath("$.skipped[0].id").value(done));
        assertThat(jdbc.sql("SELECT status FROM jobs WHERE id = ?").param(failed).query(String.class).single())
                .isEqualTo("PENDING");

        TestVenue a = venue("ADMIN", LocalDate.of(2026, 10, 1));
        TestVenue b = venue("ADMIN", LocalDate.of(2026, 10, 1));
        mvc.perform(auth(json(post("/api/admin/venues/bulk-geocode"), "{\"ids\": [%d, %d]}".formatted(a.id, b.id))))
                .andExpect(jsonPath("$.done").value(2));
        mvc.perform(auth(json(post("/api/admin/venues/bulk-geocode"), "{\"ids\": [%d]}".formatted(a.id))))
                .andExpect(jsonPath("$.skipped[0].reason", containsString("đang chờ")));
        jdbc.sql("DELETE FROM jobs WHERE id IN (?, ?) OR type = 'geocode_venue'").params(failed, done).update();
    }

    // ---------------------------------------------------------------- bulk review

    @Test
    void bulkApprovalSkipsProposalsThatNeedAHumanLook() throws Exception {
        TestVenue clean = venue("ADMIN", LocalDate.of(2026, 10, 1));
        TestVenue warned = venue("ADMIN", LocalDate.of(2026, 10, 1));
        TestVenue approx = venue("ADMIN", LocalDate.of(2026, 10, 1));
        TestVenue stale = venue("ADMIN", LocalDate.of(2026, 10, 1));
        long ok = proposal(clean.id, null, "EVENT", event("Sạch"), 1, 0.9);
        long withWarning = proposal(warned.id, null, "EVENT", """
                {"type": "OTHER", "title": "Có cảnh báo", "startDate": "2026-12-10", "endDate": "2026-12-20",
                 "warnings": ["Không rõ năm"]}""", 1, 0.9);
        long approximate = proposal(approx.id, null, "ADDRESS", """
                {"address": "Ngõ 34 Trần Thái Tông, Hà Nội", "lat": 21.0336, "lng": 105.788, "wardMatched": true,
                 "approximate": true}""", 1, 0.6);
        long outdated = proposal(stale.id, null, "PRICE_LIST", priceContent(50000), 0, 0.9);
        long reviewed = proposal(clean.id, null, "EVENT", event("Đã từ chối"), 1, 0.9);
        mvc.perform(auth(json(post("/api/admin/proposals/" + reviewed + "/reject"), "{\"note\": \"Trùng\"}")))
                .andExpect(status().isOk());

        mvc.perform(auth(json(post("/api/admin/proposals/bulk-approve"), """
                {"ids": [%d, %d, %d, %d, %d, %d]}""".formatted(ok, withWarning, approximate, outdated, reviewed, ok))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(1))
                .andExpect(jsonPath("$.skipped", hasSize(4)))
                .andExpect(jsonPath("$.skipped[0].label").value(warned.name))
                .andExpect(jsonPath("$.skipped[0].reason", containsString("Không rõ năm")))
                .andExpect(jsonPath("$.skipped[1].reason", containsString("gần đúng")))
                .andExpect(jsonPath("$.skipped[2].reason", containsString("đã đổi")))
                .andExpect(jsonPath("$.skipped[3].reason", containsString("đã được xử lý")));
        assertThat(jdbc.sql("SELECT id || ' ' || status FROM proposals WHERE id IN (?, ?, ?, ?) ORDER BY id")
                .params(ok, withWarning, approximate, outdated).query(String.class).list())
                .containsExactly(ok + " APPROVED", withWarning + " PENDING", approximate + " PENDING", outdated + " PENDING");

        mvc.perform(auth(json(post("/api/admin/proposals/bulk-reject"), """
                {"ids": [%d, %d], "note": " "}""".formatted(withWarning, approximate))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.note").exists());
        mvc.perform(auth(json(post("/api/admin/proposals/bulk-reject"), "{\"ids\": [], \"note\": \"Sai\"}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.ids").exists());
        mvc.perform(auth(json(post("/api/admin/proposals/bulk-reject"), """
                {"ids": [%d, %d], "note": "Ảnh cũ"}""".formatted(withWarning, approximate))))
                .andExpect(jsonPath("$.done").value(2));
        assertThat(jdbc.sql("SELECT DISTINCT status || ' ' || review_note FROM proposals WHERE id IN (?, ?)")
                .params(withWarning, approximate).query(String.class).list()).containsExactly("REJECTED Ảnh cũ");
        mvc.perform(json(post("/api/admin/proposals/bulk-approve"), "{\"ids\": [" + outdated + "]}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("khach@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void approveAllTakesEveryPendingProposalOfTheType() throws Exception {
        TestVenue a = venue("ADMIN", LocalDate.of(2026, 10, 1));
        TestVenue b = venue("ADMIN", LocalDate.of(2026, 10, 1));
        long first = proposal(a.id, null, "EVENT", event("Một"), 1, 0.9);
        long second = proposal(b.id, null, "EVENT", event("Hai"), 1, 0.5);
        long address = proposal(b.id, null, "ADDRESS", """
                {"address": "12 Ngõ 34 Trần Thái Tông, Hà Nội", "lat": 21.0336, "lng": 105.788, "wardMatched": true}""", 1, 0.9);

        String preview = mvc.perform(auth(get("/api/admin/proposals/approve-all/preview").param("type", "EVENT")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long late = proposal(a.id, null, "EVENT", event("Arrived later"), 1, 0.21);
        mvc.perform(auth(post("/api/admin/proposals/approve-all"))).andExpect(status().isBadRequest());
        String res = mvc.perform(auth(json(post("/api/admin/proposals/approve-all").param("type", "EVENT"), preview)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(res, "$.done")).isGreaterThanOrEqualTo(2);
        assertThat(jdbc.sql("SELECT status FROM proposals WHERE id = ?").param(late)
                .query(String.class).single()).isEqualTo("PENDING");
        assertThat(jdbc.sql("SELECT status FROM proposals WHERE id IN (?, ?, ?) ORDER BY id")
                .params(first, second, address).query(String.class).list())
                .containsExactly("APPROVED", "APPROVED", "PENDING");
        mvc.perform(auth(post("/api/admin/proposals/approve-all").param("type", "BOGUS")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void approveAllClearsAVenuesEventsAndThePreviewCountsTheUnsureOnes() throws Exception {
        jdbc.sql("DELETE FROM proposals WHERE status = 'PENDING'").update();
        TestVenue venue = venue("ADMIN", LocalDate.of(2026, 10, 1));
        TestVenue other = venue("ADMIN", LocalDate.of(2026, 10, 1));
        TestVenue merged = venue("ADMIN", LocalDate.of(2026, 10, 1));
        long sure = proposal(venue.id, null, "EVENT", event("Một"), 1, 1.0);
        long atThreshold = proposal(venue.id, null, "EVENT", event("Hai"), 1, 0.85);
        long unsure = proposal(venue.id, null, "EVENT", event("Ba"), 1, 0.84);
        long outdated = proposal(venue.id, null, "EVENT", event("Bốn"), 0, 0.3);
        // less sure than the events, yet approved before they bump the venue version
        long price = proposal(venue.id, null, "PRICE_LIST", priceContent(50000), 1, 0.7);
        long secondPrice = proposal(venue.id, null, "PRICE_LIST", priceContent(60000), 1, 0.6);
        long outdatedPrice = proposal(other.id, null, "PRICE_LIST", priceContent(50000), 0, 0.5);
        long gone = proposal(merged.id, null, "EVENT", event("Quán đã gộp"), 1, 0.9);
        jdbc.sql("UPDATE venues SET status = 'MERGED', merged_into_id = ? WHERE id = ?").params(other.id, merged.id).update();

        mvc.perform(auth(get("/api/admin/proposals/approve-all/preview").param("type", "EVENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvable").value(4))
                .andExpect(jsonPath("$.lowConfidence").value(2))
                .andExpect(jsonPath("$.heldBack").value(1))
                .andExpect(jsonPath("$.threshold").value(0.85));
        String preview = mvc.perform(auth(get("/api/admin/proposals/approve-all/preview")))
                .andExpect(jsonPath("$.approvable").value(5))
                .andExpect(jsonPath("$.lowConfidence").value(3))
                .andExpect(jsonPath("$.heldBack").value(3))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/admin/proposals/approve-all/preview")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("khach@example.com")))
                .andExpect(status().isForbidden());

        // the preview changed nothing, and the approval does what it announced
        mvc.perform(auth(json(post("/api/admin/proposals/approve-all"), preview)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(5))
                .andExpect(jsonPath("$.skipped", hasSize(0)));
        assertThat(jdbc.sql("SELECT id FROM proposals WHERE venue_id IN (?, ?, ?) AND status = 'APPROVED' ORDER BY id")
                .params(venue.id, other.id, merged.id).query(Long.class).list())
                .containsExactly(sure, atThreshold, unsure, outdated, price);
        assertThat(jdbc.sql("SELECT id FROM proposals WHERE venue_id IN (?, ?, ?) AND status = 'PENDING' ORDER BY id")
                .params(venue.id, other.id, merged.id).query(Long.class).list())
                .containsExactly(secondPrice, outdatedPrice, gone);
    }

    @Test
    void previewCanPassFiveHundredBlockedRowsAndDetectEdits() throws Exception {
        TestVenue v = venue("ADMIN", LocalDate.of(2026, 10, 1));
        jdbc.sql("""
                INSERT INTO proposals (venue_id,target_type,content,confidence,model,prompt_version,input_hash,base_version)
                SELECT ?,'EVENT','{"warnings":["Check"]}'::jsonb,0.99,'fake','test',md5(i::text),1
                FROM generate_series(1,500) i
                """).param(v.id).update();
        long changed = proposal(v.id, null, "EVENT", event("First"), 1, 0.9);
        String preview = mvc.perform(auth(get("/api/admin/proposals/approve-all/preview").param("type", "EVENT")))
                .andExpect(jsonPath("$.approvable").value(1)).andExpect(jsonPath("$.heldBack").value(500))
                .andReturn().getResponse().getContentAsString();
        jdbc.sql("UPDATE proposals SET content = CAST(? AS jsonb) WHERE id = ?").params(event("Edited"), changed).update();
        mvc.perform(auth(json(post("/api/admin/proposals/approve-all"), preview)))
                .andExpect(jsonPath("$.done").value(0)).andExpect(jsonPath("$.skipped", hasSize(1)));
    }

    // ---------------------------------------------------------------- helpers

    private record TestVenue(long id, String slug, String name, long priceListId) {
    }

    /** Test venue with room type "Phòng nhỏ" and an active price list (40,000 VND/hour). */
    private TestVenue venue(String origin, LocalDate confirmedAt) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String slug = "duyet-" + suffix;
        String name = "Quán Duyệt " + suffix;
        long id = jdbc.sql("""
                INSERT INTO venues (name, slug, address_raw, ward, location)
                VALUES (?, ?, '1 Phố Thử, Hà Nội', 'Cầu Giấy', ST_SetSRID(ST_MakePoint(105.78, 21.02), 4326)::geography)
                RETURNING id""").params(name, slug).query(Long.class).single();
        long room = jdbc.sql("INSERT INTO room_types (venue_id, name, min_capacity, max_capacity) VALUES (?, 'Phòng nhỏ', 1, 4) RETURNING id")
                .param(id).query(Long.class).single();
        long list = jdbc.sql("""
                INSERT INTO price_lists (venue_id, origin, effective_from, confirmed_at) VALUES (?, ?, ?, ?) RETURNING id""")
                .params(id, origin, confirmedAt, confirmedAt).query(Long.class).single();
        jdbc.sql("""
                INSERT INTO price_rules (price_list_id, room_type_id, day_group, start_time, end_time, price_per_hour)
                VALUES (?, ?, '{1,2,3,4,5,6,7}', '09:00', '23:00', 40000)""").params(list, room).update();
        venues.add(id);
        return new TestVenue(id, slug, name, list);
    }

    private long source(long venueId, String kind, String url, String postedAt) {
        long id = jdbc.sql("""
                INSERT INTO sources (venue_id, kind, channel, url, posted_at)
                VALUES (?, ?, 'ADMIN_UPLOAD', ?, CAST(? AS timestamptz)) RETURNING id""")
                .params(venueId, kind, url, postedAt).query(Long.class).single();
        sources.add(id);
        return id;
    }

    private long proposal(long venueId, Long sourceId, String type, String content, int baseVersion, double confidence) {
        return jdbc.sql("""
                INSERT INTO proposals (source_id, venue_id, target_type, content, confidence, model, prompt_version,
                                       input_hash, base_version)
                VALUES (?, ?, ?, CAST(? AS jsonb), ?, 'fake-model', 'test-v1', ?, ?) RETURNING id""")
                .params(sourceId, venueId, type, content, (float) confidence, UUID.randomUUID().toString(), baseVersion)
                .query(Long.class).single();
    }

    private static String priceContent(int smallPrice) {
        return """
                {"effectiveFrom": null,
                 "roomTypes": [{"name": "Phòng nhỏ", "minCapacity": 1, "maxCapacity": 4},
                               {"name": "Phòng lớn", "minCapacity": 6, "maxCapacity": 10}],
                 "rules": [{"roomType": "Phòng nhỏ", "days": [1,2,3,4,5,6,7], "start": "09:00", "end": "23:00",
                            "pricePerHour": %d, "unitGuessed": false},
                           {"roomType": "Phòng lớn", "days": [1,2,3,4,5,6,7], "start": "09:00", "end": "02:00",
                            "pricePerHour": 120000, "unitGuessed": false}],
                 "warnings": []}""".formatted(smallPrice);
    }

    private static String event(String title) {
        return """
                {"type": "OTHER", "title": "%s", "startDate": "2026-12-10", "endDate": "2026-12-20"}""".formatted(title);
    }

    private int dataVersion(long venueId) {
        return jdbc.sql("SELECT data_version FROM venues WHERE id = ?").param(venueId).query(Integer.class).single();
    }

    private long auditCount(String action, long entityId) {
        return jdbc.sql("SELECT count(*) FROM audit_log WHERE action = ? AND entity_id = ?").params(action, entityId)
                .query(Long.class).single();
    }

    private <B extends AbstractMockHttpServletRequestBuilder<B>> B auth(B req) {
        return req.header(HttpHeaders.AUTHORIZATION, "Bearer " + admin);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, String body) {
        return req.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String token(String email) throws Exception {
        String body = mvc.perform(json(post("/api/auth/login"), """
                {"email": "%s", "password": "matkhau123"}""".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }
}
