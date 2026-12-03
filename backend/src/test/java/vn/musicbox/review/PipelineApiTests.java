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
        mvc.perform(auth(post("/api/admin/jobs/" + failed + "/retry"))).andExpect(status().isNoContent());
        assertThat(jdbc.sql("SELECT status || ' ' || attempts FROM jobs WHERE id = ?").param(failed)
                .query(String.class).single()).isEqualTo("PENDING 0");
        mvc.perform(auth(post("/api/admin/jobs/" + failed + "/retry")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("JOB_NOT_FAILED"));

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
