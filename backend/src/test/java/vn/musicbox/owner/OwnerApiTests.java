package vn.musicbox.owner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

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
import vn.musicbox.MutableClock;

/** Owner claims, removal requests, owner portal, owner confirmation and notifications (API server). */
@ApiIntegrationTest
class OwnerApiTests {

    private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13 };
    private static final byte[] PDF = "%PDF-1.7\n1 0 obj\n".getBytes();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MutableClock clock;

    private String admin;
    private final List<Long> venues = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        clock.set(LocalDateTime.of(2026, 12, 10, 10, 0));
        admin = token("admin@example.com");
    }

    @AfterEach
    void cleanUp() {
        clock.reset();
        if (!venues.isEmpty()) {
            String ids = venues.stream().map(String::valueOf).collect(Collectors.joining(","));
            jdbc.sql("DELETE FROM price_lists WHERE venue_id IN (" + ids + ")").update();
            jdbc.sql("DELETE FROM proposals WHERE venue_id IN (" + ids + ")").update();
            jdbc.sql("DELETE FROM events WHERE venue_id IN (" + ids + ")").update();
            jdbc.sql("DELETE FROM sources WHERE venue_id IN (" + ids + ")").update();
            jdbc.sql("DELETE FROM venues WHERE id IN (" + ids + ")").update();
        }
        jdbc.sql("DELETE FROM jobs WHERE type IN ('send_notification', 'read_post')").update();
        venues.clear();
    }

    // ---------------------------------------------------------------- claims

    @Test
    void claimWithEvidenceIsApprovedAndCompetingClaimsAreRejected() throws Exception {
        TestVenue v = venue(null);
        User a = user();
        User b = user();

        mvc.perform(as(a, multipart("/api/venues/" + v.id + "/claims").param("message", "Tôi là chủ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EVIDENCE_REQUIRED"));
        mvc.perform(as(a, multipart("/api/venues/" + v.id + "/claims")
                        .file(new MockMultipartFile("file", "x.svg", "image/svg+xml", "<svg/>".getBytes()))))
                .andExpect(jsonPath("$.code").value("EVIDENCE_TYPE"));
        long claimA = created(mvc.perform(as(a, multipart("/api/venues/" + v.id + "/claims")
                        .file(new MockMultipartFile("file", "giay-phep.pdf", "application/pdf", PDF))
                        .param("message", "Giấy đăng ký kinh doanh đính kèm")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        mvc.perform(as(a, multipart("/api/venues/" + v.id + "/claims")
                        .file(new MockMultipartFile("file", "giay-phep.pdf", "application/pdf", PDF))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CLAIM_PENDING"));
        long claimB = created(mvc.perform(as(b, multipart("/api/venues/" + v.id + "/claims")
                        .file(new MockMultipartFile("file", "anh.png", "image/png", PNG))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        mvc.perform(as(a, get("/api/me/claims")))
                .andExpect(jsonPath("$[0].id").value(claimA))
                .andExpect(jsonPath("$[0].status").value("PENDING"));
        mvc.perform(as(a, get("/api/admin/claims"))).andExpect(status().isForbidden());
        mvc.perform(auth(get("/api/admin/claims")))
                .andExpect(jsonPath("$.items[?(@.id == " + claimA + ")].message").value(hasItem("Giấy đăng ký kinh doanh đính kèm")))
                .andExpect(jsonPath("$.items[?(@.id == " + claimB + ")].userEmail").value(hasItem(b.email)));
        mvc.perform(auth(get("/api/admin/claims/" + claimA + "/evidence")))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(content().bytes(PDF));

        mvc.perform(auth(post("/api/admin/claims/" + claimA + "/approve"))).andExpect(status().isNoContent());
        assertThat(jdbc.sql("SELECT owner_id FROM venues WHERE id = ?").param(v.id).query(Long.class).single())
                .isEqualTo(a.id);
        assertThat(jdbc.sql("SELECT status || ':' || review_note FROM owner_claims WHERE id = ?").param(claimB)
                .query(String.class).single()).startsWith("REJECTED:");
        assertThat(notifications(a.id)).singleElement().asString().contains("đã được duyệt");
        assertThat(notifications(b.id)).singleElement().asString().contains("không được duyệt");
        assertThat(jdbc.sql("SELECT count(*) FROM jobs WHERE type = 'send_notification' AND payload ->> 'notificationId' IN "
                + "(SELECT id::text FROM notifications WHERE user_id IN (?, ?))").params(a.id, b.id)
                .query(Long.class).single()).isEqualTo(2);
        assertThat(auditCount("CLAIM_APPROVED", claimA)).isEqualTo(1);

        mvc.perform(as(a, get("/api/me"))).andExpect(jsonPath("$.owner").value(true));
        mvc.perform(as(a, get("/api/owner/venues"))).andExpect(jsonPath("$[*].id").value(hasItem((int) v.id)));
        mvc.perform(get("/api/venues/" + v.slug)).andExpect(jsonPath("$.hasOwner").value(true));
        mvc.perform(as(user(), multipart("/api/venues/" + v.id + "/claims")
                        .file(new MockMultipartFile("file", "anh.png", "image/png", PNG))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VENUE_HAS_OWNER"));
        mvc.perform(auth(post("/api/admin/claims/" + claimA + "/approve")))
                .andExpect(jsonPath("$.code").value("REQUEST_ALREADY_REVIEWED"));
    }

    @Test
    void rejectedClaimNeedsReasonAndTellsTheUser() throws Exception {
        TestVenue v = venue(null);
        User a = user();
        long claim = created(mvc.perform(as(a, multipart("/api/venues/" + v.id + "/claims")
                        .file(new MockMultipartFile("file", "anh.png", "image/png", PNG))))
                .andReturn().getResponse().getContentAsString());
        mvc.perform(auth(json(post("/api/admin/claims/" + claim + "/reject"), "{\"note\": \" \"}")))
                .andExpect(status().isBadRequest());
        mvc.perform(auth(json(post("/api/admin/claims/" + claim + "/reject"), "{\"note\": \"Ảnh không rõ\"}")))
                .andExpect(status().isNoContent());
        assertThat(notifications(a.id)).singleElement().asString().contains("Ảnh không rõ");
        assertThat(jdbc.sql("SELECT owner_id FROM venues WHERE id = ?").param(v.id).query(Long.class).optional())
                .isEmpty();
    }

    // ---------------------------------------------------------------- removal requests

    @Test
    void removalRequestsNeedEvidenceUnlessFromTheOwnerAndAreAppliedByAdmin() throws Exception {
        User owner = user();
        TestVenue v = venue(owner.id);
        jdbc.sql("""
                INSERT INTO events (venue_id, type, title, start_date, end_date) VALUES
                (?, 'PROMOTION', 'Khuyến mãi cũ', '2026-11-01', '2026-11-30'),
                (?, 'PROMOTION', 'Giảm 20% tháng 12', '2026-12-01', '2026-12-31')""").params(v.id, v.id).update();
        User stranger = user();

        mvc.perform(as(stranger, multipart("/api/venues/" + v.id + "/removal-requests")
                        .param("scope", "VENUE").param("reason", "Quán đã đóng cửa")))
                .andExpect(jsonPath("$.code").value("EVIDENCE_REQUIRED"));
        long byOwner = created(mvc.perform(as(owner, multipart("/api/venues/" + v.id + "/removal-requests")
                        .param("scope", "EVENTS").param("reason", "Khuyến mãi đã dừng sớm")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        long byStranger = created(mvc.perform(as(stranger, multipart("/api/venues/" + v.id + "/removal-requests")
                        .file(new MockMultipartFile("file", "anh.png", "image/png", PNG))
                        .param("scope", "VENUE").param("reason", "Tôi là chủ mới, quán đã đóng")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        mvc.perform(auth(get("/api/admin/removals")))
                .andExpect(jsonPath("$.items[?(@.id == " + byOwner + ")].requesterIsOwner").value(hasItem(true)))
                .andExpect(jsonPath("$.items[?(@.id == " + byStranger + ")].hasEvidence").value(hasItem(true)));
        mvc.perform(auth(json(post("/api/admin/removals/" + byOwner + "/resolve"), "{\"action\": \"DONE\"}")))
                .andExpect(status().isNoContent());
        assertThat(jdbc.sql("SELECT title FROM events WHERE venue_id = ?").param(v.id).query(String.class).list())
                .containsExactly("Khuyến mãi cũ");
        mvc.perform(auth(json(post("/api/admin/removals/" + byStranger + "/resolve"), "{\"action\": \"REJECTED\"}")))
                .andExpect(jsonPath("$.code").value("NOTE_REQUIRED"));
        mvc.perform(auth(json(post("/api/admin/removals/" + byStranger + "/resolve"), "{\"action\": \"DONE\"}")))
                .andExpect(status().isNoContent());
        assertThat(jdbc.sql("SELECT status FROM venues WHERE id = ?").param(v.id).query(String.class).single())
                .isEqualTo("HIDDEN");
        assertThat(notifications(stranger.id)).singleElement().asString().contains("đã được xử lý");
        mvc.perform(as(owner, get("/api/me/removal-requests")))
                .andExpect(jsonPath("$[0].scope").value("EVENTS"))
                .andExpect(jsonPath("$[0].status").value("DONE"));
    }

    // ---------------------------------------------------------------- owner portal

    @Test
    void portalIsOnlyForTheOwnerAndKeepsAdminOnlyFields() throws Exception {
        User owner = user();
        TestVenue v = venue(owner.id);
        mvc.perform(as(user(), get("/api/owner/venues/" + v.id))).andExpect(status().isForbidden());
        mvc.perform(auth(get("/api/owner/venues/" + v.id))).andExpect(status().isForbidden());

        String info = mvc.perform(as(owner, get("/api/owner/venues/" + v.id + "/info")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        int version = JsonPath.read(info, "$.dataVersion");
        mvc.perform(as(owner, json(put("/api/owner/venues/" + v.id + "/info"), """
                {"name": "Quán Mới Tên", "address": "2 Phố Thử, Hà Nội", "ward": "Cầu Giấy", "lat": 21.02, "lng": 105.78,
                 "phone": "0912345678", "status": "CLOSED", "chainSlug": null, "fanpageUrl": "https://facebook.com/gia",
                 "minBookingMinutes": 90, "dataVersion": %d}""".formatted(version))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Quán Mới Tên"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.fanpageUrl").doesNotExist())
                .andExpect(jsonPath("$.minBookingMinutes").value(90));
        mvc.perform(as(owner, json(put("/api/owner/venues/" + v.id + "/info"), """
                {"name": "Lại", "dataVersion": %d}""".formatted(version))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VENUE_VERSION_CONFLICT"));
    }

    @Test
    void openingHoursAllowOvernightAnd24HoursButNoOverlap() throws Exception {
        User owner = user();
        TestVenue v = venue(owner.id);
        mvc.perform(as(owner, json(put("/api/owner/venues/" + v.id + "/opening-hours"), """
                {"venueVersion": %d, "hours": [{"weekday": 1, "open": "18:00", "close": "02:00"},
                                               {"weekday": 2, "open": "01:00", "close": "10:00"}]}""".formatted(version(v)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OPENING_HOURS_INVALID"))
                .andExpect(jsonPath("$.problems[0]").value(containsString("chồng")));
        mvc.perform(as(owner, json(put("/api/owner/venues/" + v.id + "/opening-hours"), """
                {"venueVersion": %d, "hours": [{"weekday": 7, "open": "20:00", "close": "03:00"},
                                               {"weekday": 1, "open": "02:00", "close": "12:00"}]}""".formatted(version(v)))))
                .andExpect(jsonPath("$.code").value("OPENING_HOURS_INVALID"));

        mvc.perform(as(owner, json(put("/api/owner/venues/" + v.id + "/opening-hours"), """
                {"venueVersion": %d, "hours": [{"weekday": 5, "open": "18:00", "close": "02:00"},
                                               {"weekday": 6, "open": "02:00", "close": "02:00"},
                                               {"weekday": 7, "open": "00:00", "close": "00:00"}]}""".formatted(version(v)))))
                .andExpect(jsonPath("$.code").value("OPENING_HOURS_INVALID"));
        mvc.perform(as(owner, json(put("/api/owner/venues/" + v.id + "/opening-hours"), """
                {"venueVersion": %d, "hours": [{"weekday": 5, "open": "18:00", "close": "02:00"},
                                               {"weekday": 6, "open": "09:00", "close": "23:00"},
                                               {"weekday": 7, "open": "00:00", "close": "00:00"}]}""".formatted(version(v)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openingHours", hasSize(3)));
        mvc.perform(get("/api/venues/" + v.slug))
                .andExpect(jsonPath("$.openingHours[?(@.weekday == 5)].overnight").value(hasItem(true)));
        assertThat(auditCount("OPENING_HOURS_UPDATED", v.id)).isEqualTo(1);
    }

    @Test
    void roomsCanBeRenamedAddedAndRemovedUnlessStillUsed() throws Exception {
        User owner = user();
        TestVenue v = venue(owner.id);
        String data = mvc.perform(as(owner, get("/api/owner/venues/" + v.id))).andReturn().getResponse().getContentAsString();
        int smallId = JsonPath.read(data, "$.roomTypes[0].id");

        String saved = mvc.perform(as(owner, json(put("/api/owner/venues/" + v.id + "/rooms"), """
                {"venueVersion": %d,
                 "roomTypes": [{"id": %d, "name": "Phòng nhỏ", "minCapacity": 1, "maxCapacity": 4},
                               {"name": "Phòng lớn", "minCapacity": 6, "maxCapacity": 12}],
                 "rooms": [{"name": "P1", "roomType": "Phòng nhỏ", "active": true},
                           {"name": "P2", "roomType": "phong lon", "active": true}]}""".formatted(version(v), smallId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rooms", hasSize(2)))
                .andReturn().getResponse().getContentAsString();
        int p1 = JsonPath.<List<Integer>>read(saved, "$.rooms[?(@.name == 'P1')].id").getFirst();
        int p2 = JsonPath.<List<Integer>>read(saved, "$.rooms[?(@.name == 'P2')].id").getFirst();

        // Phòng nhỏ has price rules: cannot be removed
        mvc.perform(as(owner, json(put("/api/owner/venues/" + v.id + "/rooms"), """
                {"venueVersion": %d, "roomTypes": [{"name": "Phòng lớn", "minCapacity": 6, "maxCapacity": 12}],
                 "rooms": []}""".formatted(version(v)))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROOM_TYPE_IN_USE"));
        // swap names, drop P2 and the big room type
        mvc.perform(as(owner, json(put("/api/owner/venues/" + v.id + "/rooms"), """
                {"venueVersion": %d,
                 "roomTypes": [{"id": %d, "name": "Phòng nhỏ", "minCapacity": 1, "maxCapacity": 4}],
                 "rooms": [{"id": %d, "name": "Phòng A", "roomType": "Phòng nhỏ", "active": false}]}"""
                .formatted(version(v), smallId, p1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roomTypes", hasSize(1)))
                .andExpect(jsonPath("$.rooms[0].name").value("Phòng A"))
                .andExpect(jsonPath("$.rooms[0].active").value(false));
        assertThat(jdbc.sql("SELECT count(*) FROM rooms WHERE id = ?").param(p2).query(Long.class).single()).isZero();
    }

    @Test
    void ownerPriceListIsPublishedImmediatelyWithOriginOwner() throws Exception {
        User owner = user();
        TestVenue v = venue(owner.id);
        mvc.perform(as(owner, json(put("/api/owner/venues/" + v.id + "/price-list"), """
                {"venueVersion": %d, "draft": {"roomTypes": [], "rules": [
                  {"roomType": "Phòng nhỏ", "days": [1,2,3,4,5,6,7], "start": "09:00", "end": "23:00", "pricePerHour": 50000},
                  {"roomType": "Phòng nhỏ", "days": [6], "start": "20:00", "end": "23:30", "pricePerHour": 70000}]}}"""
                .formatted(version(v)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRICE_DRAFT_INVALID"));
        mvc.perform(as(owner, json(put("/api/owner/venues/" + v.id + "/price-list"), """
                {"venueVersion": %d, "draft": {"roomTypes": [], "rules": [
                  {"roomType": "Phòng nhỏ", "days": [1,2,3,4,5,6,7], "start": "09:00", "end": "23:00", "pricePerHour": 50000}]}}"""
                .formatted(version(v)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priceOrigin").value("OWNER"))
                .andExpect(jsonPath("$.priceConfirmedAt").value("2026-12-10"));
        assertThat(jdbc.sql("SELECT status FROM price_lists WHERE id = ?").param(v.priceListId).query(String.class)
                .single()).isEqualTo("SUPERSEDED");
        mvc.perform(get("/api/venues/" + v.slug))
                .andExpect(jsonPath("$.priceList.origin").value("OWNER"))
                .andExpect(jsonPath("$.priceList.groups[0].rules[0].pricePerHour").value(50000));
    }

    @Test
    void ownerPostNeedsContentAndGoesToTheReadPostJob() throws Exception {
        User owner = user();
        TestVenue v = venue(owner.id);
        mvc.perform(as(owner, multipart("/api/owner/venues/" + v.id + "/sources")
                        .param("url", "https://www.facebook.com/quan/posts/1")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SOURCE_LINK_ONLY"));
        String res = mvc.perform(as(owner, multipart("/api/owner/venues/" + v.id + "/sources")
                        .file(new MockMultipartFile("file", "gia.png", "image/png", PNG))
                        .param("text", "Bảng giá mới từ 1/1").param("url", "https://www.facebook.com/quan/posts/1")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long source = ((Number) JsonPath.read(res, "$.sourceId")).longValue();
        Map<String, Object> row = jdbc.sql("SELECT kind, channel FROM sources WHERE id = ?").param(source).query().singleRow();
        assertThat(row).containsEntry("kind", "OWNER").containsEntry("channel", "OWNER_SUBMIT");
        assertThat(jdbc.sql("SELECT type FROM jobs WHERE id = ?").param(((Number) JsonPath.read(res, "$.jobId")).longValue())
                .query(String.class).single()).isEqualTo("read_post");
        mvc.perform(as(owner, get("/api/owner/venues/" + v.id + "/sources")))
                .andExpect(jsonPath("$.items[0].id").value(source));
        mvc.perform(as(owner, get("/api/owner/venues/" + v.id + "/sources/" + source + "/file")))
                .andExpect(content().bytes(PNG));
        mvc.perform(as(user(), multipart("/api/owner/venues/" + v.id + "/sources").param("text", "x")))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- owner confirmation

    @Test
    void ownerConfirmsLineByLineAndAcceptedLinesArePublishedAsOwnerConfirmed() throws Exception {
        User owner = user();
        TestVenue v = venue(owner.id);
        long source = ownerSource(v.id);
        long proposal = awaiting(v.id, source, "PRICE_LIST", """
                {"roomTypes": [{"name": "Phòng nhỏ", "minCapacity": 1, "maxCapacity": 4},
                               {"name": "Phòng lớn", "minCapacity": 6, "maxCapacity": 10}],
                 "rules": [{"roomType": "Phòng nhỏ", "days": [1,2,3,4,5,6,7], "start": "09:00", "end": "23:00", "pricePerHour": 45000},
                           {"roomType": "Phòng lớn", "days": [1,2,3,4,5,6,7], "start": "09:00", "end": "23:00", "pricePerHour": 90000}]}""",
                version(v));

        mvc.perform(as(owner, get("/api/owner/venues/" + v.id + "/proposals")))
                .andExpect(jsonPath("$[0].id").value(proposal))
                .andExpect(jsonPath("$[0].escalatesAt").exists());
        String detail = mvc.perform(as(owner, get("/api/owner/venues/" + v.id + "/proposals/" + proposal)))
                .andExpect(jsonPath("$.lines", hasSize(3)))
                .andExpect(jsonPath("$.stale").value(false))
                .andExpect(jsonPath("$.source.contentText").value("Bảng giá mới"))
                .andReturn().getResponse().getContentAsString();
        String changed = JsonPath.<List<String>>read(detail, "$.lines[?(@.kind == 'CHANGED')].key").getFirst();
        String added = JsonPath.<List<String>>read(detail, "$.lines[?(@.kind == 'ADDED')].key").getFirst();
        String type = JsonPath.<List<String>>read(detail, "$.lines[?(@.kind == 'ROOM_TYPE_ADDED')].key").getFirst();

        // the venue changed meanwhile: re-compare before writing
        jdbc.sql("UPDATE venues SET data_version = data_version + 1 WHERE id = ?").param(v.id).update();
        String decisions = """
                [{"key": "%s", "action": "ACCEPT", "pricePerHour": 48000},
                 {"key": "%s", "action": "DROP"}, {"key": "%s", "action": "DROP"}]""".formatted(changed, added, type);
        mvc.perform(as(owner, json(post("/api/owner/venues/" + v.id + "/proposals/" + proposal + "/confirm"),
                        "{\"venueVersion\": %d, \"decisions\": %s}".formatted(version(v) - 1, decisions))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VENUE_VERSION_CONFLICT"));
        mvc.perform(as(owner, get("/api/owner/venues/" + v.id + "/proposals/" + proposal)))
                .andExpect(jsonPath("$.stale").value(true));
        mvc.perform(as(owner, json(post("/api/owner/venues/" + v.id + "/proposals/" + proposal + "/confirm"),
                        "{\"venueVersion\": %d, \"decisions\": [{\"key\": \"%s\", \"action\": \"ACCEPT\"}]}"
                                .formatted(version(v), changed))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_LINES_CHANGED"));

        mvc.perform(as(owner, json(post("/api/owner/venues/" + v.id + "/proposals/" + proposal + "/confirm"),
                        "{\"venueVersion\": %d, \"decisions\": %s}".formatted(version(v), decisions))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.accepted").value(1))
                .andExpect(jsonPath("$.total").value(3));
        mvc.perform(get("/api/venues/" + v.slug))
                .andExpect(jsonPath("$.priceList.origin").value("OWNER_CONFIRMED"))
                .andExpect(jsonPath("$.priceList.confirmedAt").value("2026-12-10"))
                .andExpect(jsonPath("$.priceList.groups", hasSize(1)))
                .andExpect(jsonPath("$.priceList.groups[0].rules[0].pricePerHour").value(48000));
        Map<String, Object> p = jdbc.sql("SELECT status, reviewer_id, review_note FROM proposals WHERE id = ?")
                .param(proposal).query().singleRow();
        assertThat(((Number) p.get("reviewer_id")).longValue()).isEqualTo(owner.id);
        assertThat(p.get("review_note")).isEqualTo("Chủ quán chấp nhận 1/3 thay đổi");
        assertThat(auditCount("PROPOSAL_CONFIRMED", proposal)).isEqualTo(1);
        mvc.perform(as(owner, json(post("/api/owner/venues/" + v.id + "/proposals/" + proposal + "/confirm"),
                        "{\"venueVersion\": %d, \"decisions\": []}".formatted(version(v)))))
                .andExpect(jsonPath("$.code").value("PROPOSAL_ALREADY_REVIEWED"));
    }

    @Test
    void eventsCanBeEditedOrDismissedAndEscalatedProposalsBelongToTheAdmin() throws Exception {
        User owner = user();
        TestVenue v = venue(owner.id);
        long source = ownerSource(v.id);
        String event = """
                {"type": "PROMOTION", "title": "Giảm 20%", "conditions": null, "startDate": "2026-12-10",
                 "endDate": "2027-01-09", "endGuessed": true}""";
        long keep = awaiting(v.id, source, "EVENT", event, version(v));
        long drop = awaiting(v.id, source, "EVENT", event.replace("Giảm 20%", "Tặng nước"), version(v));
        long late = awaiting(v.id, source, "EVENT", event.replace("Giảm 20%", "Mở cửa lại"), version(v));
        jdbc.sql("UPDATE proposals SET status = 'PENDING' WHERE id = ?").param(late).update();

        mvc.perform(as(owner, json(post("/api/owner/venues/" + v.id + "/proposals/" + keep + "/confirm"), """
                {"venueVersion": %d, "event": {"type": "PROMOTION", "title": "Giảm 20%% giờ vàng",
                 "startDate": "2026-12-10", "endDate": "2026-12-31", "endGuessed": false}}""".formatted(version(v)))))
                .andExpect(jsonPath("$.status").value("APPROVED"));
        mvc.perform(as(owner, post("/api/owner/venues/" + v.id + "/proposals/" + drop + "/dismiss")))
                .andExpect(jsonPath("$.status").value("REJECTED"));
        mvc.perform(as(owner, post("/api/owner/venues/" + v.id + "/proposals/" + late + "/dismiss")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_ESCALATED"));
        mvc.perform(get("/api/venues/" + v.slug))
                .andExpect(jsonPath("$.events[*].title").value(hasItem("Giảm 20% giờ vàng")))
                .andExpect(jsonPath("$.events", hasSize(1)));

        // the admin approves the escalated one; the owner's own post is not blocked by the 30-day rule
        mvc.perform(auth(json(post("/api/admin/proposals/" + late + "/approve"),
                        "{\"venueVersion\": %d}".formatted(version(v)))))
                .andExpect(status().isOk());
        mvc.perform(as(user(), get("/api/owner/venues/" + v.id + "/proposals/" + keep))).andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- notifications

    @Test
    void notificationsAreListedAndMarkedReadPerUser() throws Exception {
        User a = user();
        User b = user();
        long first = notification(a.id, "Thông báo 1");
        notification(a.id, "Thông báo 2");
        long other = notification(b.id, "Của người khác");

        mvc.perform(as(a, get("/api/me/notifications")))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.unread").value(2));
        mvc.perform(as(a, post("/api/me/notifications/" + other + "/read"))).andExpect(status().isNotFound());
        mvc.perform(as(a, post("/api/me/notifications/" + first + "/read"))).andExpect(status().isNoContent());
        mvc.perform(as(a, get("/api/me/notifications"))).andExpect(jsonPath("$.unread").value(1));
        mvc.perform(as(a, post("/api/me/notifications/read-all"))).andExpect(status().isNoContent());
        mvc.perform(as(a, get("/api/me/notifications"))).andExpect(jsonPath("$.unread").value(0));
        mvc.perform(as(b, get("/api/me/notifications"))).andExpect(jsonPath("$.unread").value(1));
    }

    // ---------------------------------------------------------------- helpers

    private record User(long id, String email, String token) {
    }

    private record TestVenue(long id, String slug, long priceListId) {
    }

    private User user() throws Exception {
        String email = "chu-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String body = mvc.perform(json(post("/api/auth/register"), """
                {"email": "%s", "password": "matkhau123", "displayName": "Chủ Thử"}""".formatted(email)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return new User(((Number) JsonPath.read(body, "$.user.id")).longValue(), email,
                JsonPath.read(body, "$.accessToken"));
    }

    /** Venue with room type "Phòng nhỏ" and an ADMIN price list (40,000 VND/hour, 09:00 - 23:00 daily). */
    private TestVenue venue(Long ownerId) {
        String slug = "chu-" + UUID.randomUUID().toString().substring(0, 8);
        long id = jdbc.sql("""
                INSERT INTO venues (name, slug, address_raw, ward, location, owner_id)
                VALUES (?, ?, '1 Phố Thử, Hà Nội', 'Cầu Giấy', ST_SetSRID(ST_MakePoint(105.78, 21.02), 4326)::geography, ?)
                RETURNING id""").params("Quán " + slug, slug, ownerId).query(Long.class).single();
        venues.add(id);
        long room = jdbc.sql("INSERT INTO room_types (venue_id, name, min_capacity, max_capacity) VALUES (?, 'Phòng nhỏ', 1, 4) RETURNING id")
                .param(id).query(Long.class).single();
        long list = jdbc.sql("""
                INSERT INTO price_lists (venue_id, origin, effective_from, confirmed_at)
                VALUES (?, 'ADMIN', '2026-10-01', '2026-10-01') RETURNING id""").param(id).query(Long.class).single();
        jdbc.sql("""
                INSERT INTO price_rules (price_list_id, room_type_id, day_group, start_time, end_time, price_per_hour)
                VALUES (?, ?, '{1,2,3,4,5,6,7}', '09:00', '23:00', 40000)""").params(list, room).update();
        return new TestVenue(id, slug, list);
    }

    private long ownerSource(long venueId) {
        return jdbc.sql("""
                INSERT INTO sources (venue_id, kind, channel, content_text, collected_at, result)
                VALUES (?, 'OWNER', 'OWNER_SUBMIT', 'Bảng giá mới', now(), 'CHANGED') RETURNING id""")
                .param(venueId).query(Long.class).single();
    }

    private long awaiting(long venueId, long sourceId, String type, String content, int baseVersion) {
        return jdbc.sql("""
                INSERT INTO proposals (source_id, venue_id, target_type, content, confidence, model, prompt_version,
                                       input_hash, base_version, status)
                VALUES (?, ?, ?, CAST(? AS jsonb), 0.9, 'fake-model', 'test-v1', ?, ?, 'AWAITING_OWNER') RETURNING id""")
                .params(sourceId, venueId, type, content, UUID.randomUUID().toString(), baseVersion)
                .query(Long.class).single();
    }

    private long notification(long userId, String text) {
        return jdbc.sql("INSERT INTO notifications (user_id, type, content) VALUES (?, 'OTHER', ?) RETURNING id")
                .params(userId, text).query(Long.class).single();
    }

    private List<String> notifications(long userId) {
        return jdbc.sql("SELECT content FROM notifications WHERE user_id = ? ORDER BY id").param(userId)
                .query(String.class).list();
    }

    private int version(TestVenue v) {
        return jdbc.sql("SELECT data_version FROM venues WHERE id = ?").param(v.id).query(Integer.class).single();
    }

    private long auditCount(String action, long entityId) {
        return jdbc.sql("SELECT count(*) FROM audit_log WHERE action = ? AND entity_id = ?").params(action, entityId)
                .query(Long.class).single();
    }

    private static long created(String body) {
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private <B extends AbstractMockHttpServletRequestBuilder<B>> B auth(B req) {
        return req.header(HttpHeaders.AUTHORIZATION, "Bearer " + admin);
    }

    private static <B extends AbstractMockHttpServletRequestBuilder<B>> B as(User user, B req) {
        return req.header(HttpHeaders.AUTHORIZATION, "Bearer " + user.token);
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
