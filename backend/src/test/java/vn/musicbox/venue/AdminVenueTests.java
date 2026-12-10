package vn.musicbox.venue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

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
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import vn.musicbox.ApiIntegrationTest;

@ApiIntegrationTest
class AdminVenueTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    private String admin;

    @BeforeEach
    void login() throws Exception {
        admin = token("admin@example.com");
    }

    // ---------------------------------------------------------------- authorization

    @Test
    void onlyAdminsCanManageVenues() throws Exception {
        mvc.perform(get("/api/admin/venues")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/venues").header(HttpHeaders.AUTHORIZATION, "Bearer " + token("khach@example.com")))
                .andExpect(status().isForbidden());
        mvc.perform(auth(get("/api/admin/venues?status=MERGED")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].slug").value("man-mat-station-cs2"));
        mvc.perform(auth(get("/api/admin/chains"))).andExpect(jsonPath("$[*].slug", hasItem("lici")));
    }

    @Test
    void listShowsAddressOwnerAndMissingLocations() throws Exception {
        long missing = jdbc.sql("SELECT count(*) FROM venues WHERE location IS NULL AND status <> 'MERGED'")
                .query(Long.class).single();
        String body = mvc.perform(auth(get("/api/admin/venues?ward=Cầu Giấy&size=200")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.missingLocation").value(missing))
                .andReturn().getResponse().getContentAsString();
        List<String> wards = JsonPath.read(body, "$.items[*].ward");
        assertThat(wards).isNotEmpty().allMatch("Cầu Giấy"::equals);
        mvc.perform(auth(get("/api/admin/venues?q=lici-music-box")))
                .andExpect(jsonPath("$.items[0].address").isString());
    }

    @Test
    void listFiltersByAddressChainMissingLocationAndOwnerWithStatsOverEverything() throws Exception {
        long all = jdbc.sql("SELECT count(*) FROM venues WHERE status <> 'MERGED'").query(Long.class).single();
        long owned = jdbc.sql("SELECT count(*) FROM venues WHERE owner_id IS NOT NULL AND status <> 'MERGED'")
                .query(Long.class).single();
        String missing = mvc.perform(auth(get("/api/admin/venues?missingLocation=true&size=200")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.all").value(all))
                .andExpect(jsonPath("$.stats.withOwner").value(owned))
                .andReturn().getResponse().getContentAsString();
        List<Boolean> located = JsonPath.read(missing, "$.items[*].hasLocation");
        assertThat(located).allMatch(b -> !b);
        String withOwner = mvc.perform(auth(get("/api/admin/venues?hasOwner=true&size=200")))
                .andExpect(jsonPath("$.total").value(owned))
                .andReturn().getResponse().getContentAsString();
        List<String> owners = JsonPath.read(withOwner, "$.items[*].ownerEmail");
        assertThat(owners).doesNotContainNull();

        String s = suffix();
        long id = createVenue("Quán Địa Chỉ " + s, 21.02, 105.84);
        jdbc.sql("UPDATE venues SET address_raw = ? WHERE id = ?").param("77 Phố Tìm Kiếm " + s).param(id).update();
        mvc.perform(auth(get("/api/admin/venues?q=pho tim kiem " + s.toLowerCase())))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id));
        String byChain = mvc.perform(auth(get("/api/admin/venues?q=Lici&size=200")))
                .andReturn().getResponse().getContentAsString();
        List<String> chains = JsonPath.read(byChain, "$.items[*].chain");
        assertThat(chains).isNotEmpty();
    }

    // ---------------------------------------------------------------- create, edit

    @Test
    void createGeneratesUniqueSlugAndShowsInSearch() throws Exception {
        String name = "Quán Thử Đống Đa " + suffix();
        String base = "quan-thu-dong-da-" + name.substring(name.lastIndexOf(' ') + 1).toLowerCase();
        String body = """
                {"name": "%s", "address": "1 Tôn Đức Thắng, Đống Đa", "ward": "Văn Miếu - Quốc Tử Giám",
                 "lat": 21.0277, "lng": 105.8355, "phone": "0912 345 678", "chainSlug": "lici",
                 "fanpageUrl": "https://facebook.com/quanthu", "minBookingMinutes": 90}""".formatted(name);

        String created = mvc.perform(auth(json(post("/api/admin/venues"), body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value(base))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.chainSlug").value("lici"))
                .andExpect(jsonPath("$.fanpageUrl").value("https://facebook.com/quanthu"))
                .andExpect(jsonPath("$.dataVersion").value(1))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(auth(json(post("/api/admin/venues"), body)))
                .andExpect(jsonPath("$.slug").value(base + "-2"));

        mvc.perform(get("/api/venues").param("q", name.toLowerCase()))
                .andExpect(jsonPath("$.items[*].slug", hasItem(base)));
        mvc.perform(get("/api/venues/" + base))
                .andExpect(jsonPath("$.minBookingMinutes").value(90))
                .andExpect(jsonPath("$.chain.slug").value("lici"));
        long id = ((Number) JsonPath.read(created, "$.id")).longValue();
        assertThat(auditCount("VENUE_CREATED", id)).isEqualTo(1);
    }

    @Test
    void updateChecksVersionAndChangesSearchResults() throws Exception {
        long id = createVenue("Quán Sửa " + suffix(), 21.0309, 105.7826);
        String slug = jdbc.sql("SELECT slug FROM venues WHERE id = ?").param(id).query(String.class).single();

        // move the venue to Hoan Kiem Lake: no longer near Cau Giay
        mvc.perform(auth(json(put("/api/admin/venues/" + id), form("Quán Đã Dời", 21.0285, 105.8542, "ACTIVE", 1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataVersion").value(2))
                .andExpect(jsonPath("$.name").value("Quán Đã Dời"));
        mvc.perform(get("/api/venues?lat=21.0309&lng=105.7826&radiusKm=1"))
                .andExpect(jsonPath("$.items[*].slug", not(hasItem(slug))));
        mvc.perform(get("/api/venues?lat=21.0285&lng=105.8542&radiusKm=0.5"))
                .andExpect(jsonPath("$.items[*].slug", hasItem(slug)));

        // resubmitting with an old version is rejected
        mvc.perform(auth(json(put("/api/admin/venues/" + id), form("Ghi đè", 21.0285, 105.8542, "ACTIVE", 1))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VENUE_VERSION_CONFLICT"));

        // hidden venue: gone from search, detail page 404
        mvc.perform(auth(json(put("/api/admin/venues/" + id), form("Quán Đã Dời", 21.0285, 105.8542, "HIDDEN", 2))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/venues/" + slug)).andExpect(status().isNotFound());
        assertThat(jdbc.sql("SELECT after->>'status' FROM audit_log WHERE action = 'VENUE_UPDATED' AND entity_id = ? "
                + "ORDER BY id DESC LIMIT 1").param(id).query(String.class).single()).isEqualTo("HIDDEN");
    }

    @Test
    void invalidFormIsRejectedPerField() throws Exception {
        mvc.perform(auth(json(post("/api/admin/venues"), """
                {"name": "", "lat": 105.85, "lng": 21.02, "phone": "123", "minBookingMinutes": 45,
                 "fanpageUrl": "facebook.com/x"}""")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.coordinatesInHanoi").exists())
                .andExpect(jsonPath("$.errors.phoneValid").exists())
                .andExpect(jsonPath("$.errors.minBookingStep").exists())
                .andExpect(jsonPath("$.errors.fanpageUrl").exists());
        mvc.perform(auth(json(post("/api/admin/venues"), """
                {"name": "Thiếu kinh độ", "lat": 21.03}""")))
                .andExpect(jsonPath("$.errors.coordinatesPaired").exists());
        mvc.perform(auth(json(post("/api/admin/venues"), """
                {"name": "Chuỗi lạ", "chainSlug": "khong-co"}""")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHAIN_NOT_FOUND"));
    }

    @Test
    void mergedVenueCannotBeEdited() throws Exception {
        long id = jdbc.sql("SELECT id FROM venues WHERE slug = 'man-mat-station-cs2'").query(Long.class).single();
        int version = jdbc.sql("SELECT data_version FROM venues WHERE id = ?").param(id).query(Integer.class).single();
        mvc.perform(auth(json(put("/api/admin/venues/" + id), form("X", null, null, "ACTIVE", version))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VENUE_MERGED"));
    }

    @Test
    void statusIsChangedInBulkExceptForMergedVenues() throws Exception {
        long a = createVenue("Quán Ẩn A " + suffix(), 21.02, 105.8);
        long b = createVenue("Quán Ẩn B " + suffix(), 21.03, 105.8);
        long merged = jdbc.sql("SELECT id FROM venues WHERE slug = 'man-mat-station-cs2'").query(Long.class).single();
        mvc.perform(auth(json(post("/api/admin/venues/bulk-status"), """
                {"ids": [%d, %d, %d], "status": "HIDDEN"}""".formatted(a, b, merged))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(2))
                .andExpect(jsonPath("$.skipped[0].id").value(merged));
        assertThat(jdbc.sql("SELECT status || ' ' || data_version FROM venues WHERE id IN (?, ?)").params(a, b)
                .query(String.class).list()).containsOnly("HIDDEN 2");
        assertThat(auditCount("VENUE_UPDATED", a)).isEqualTo(1);
        mvc.perform(auth(json(post("/api/admin/venues/bulk-status"), "{\"ids\": [%d], \"status\": \"HIDDEN\"}".formatted(a))))
                .andExpect(jsonPath("$.skipped[0].reason").value("Quán đã ở trạng thái này"));
        mvc.perform(auth(json(post("/api/admin/venues/bulk-status"), "{\"ids\": [%d], \"status\": \"MERGED\"}".formatted(a))))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- CSV import

    @Test
    void importDryRunReportsWithoutWriting() throws Exception {
        String s = suffix();
        String csv = "﻿name,address,ward,lat,lng,phone,chain,fanpage\n"
                + "Quán CSV A " + s + ",12 Láng Hạ,Láng,21.0140,105.8130,0987654321,,\n"
                + ",thiếu tên,,,,,,\n"
                + "Quán CSV B " + s + ",,,105.8,21.0,,,\n"
                + "Lici Music Box,\"153 Trần Đại Nghĩa, Bạch Mai, Hà Nội 100000, Việt Nam\",,,,,,\n"
                + "Quán CSV A " + s + ",12 Láng Hạ,,,,,,\n";
        long before = venueCount();

        mvc.perform(csv(csv, true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.created.length()").value(1))
                .andExpect(jsonPath("$.created[0].line").value(2))
                .andExpect(jsonPath("$.created[0].address").value("12 Láng Hạ"))
                .andExpect(jsonPath("$.created[0].ward").value("Láng"))
                .andExpect(jsonPath("$.created[0].hasLocation").value(true))
                .andExpect(jsonPath("$.errors[*].line", org.hamcrest.Matchers.contains(3, 4)))
                .andExpect(jsonPath("$.skipped[*].line", org.hamcrest.Matchers.contains(5, 6)));
        assertThat(venueCount()).isEqualTo(before);

        // bad rows are reported with what they said, so they can be found and fixed
        mvc.perform(csv(csv, true))
                .andExpect(jsonPath("$.errors[1].name").value("Quán CSV B " + s))
                .andExpect(jsonPath("$.errors[1].address").doesNotExist())
                .andExpect(jsonPath("$.errors[0].address").value("thiếu tên"));

        // a real import adds the valid rows and leaves the others out
        mvc.perform(csv(csv, false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created.length()").value(1))
                .andExpect(jsonPath("$.errors.length()").value(2));
        assertThat(venueCount()).isEqualTo(before + 1);
    }

    @Test
    void importCreatesVenuesChainsAndFanpages() throws Exception {
        String s = suffix();
        String chain = "Chuỗi Mới " + s;
        String csv = "name,address,ward,lat,lng,phone,chain,fanpage\n"
                + "Quán Nhập 1 " + s + ",1 Kim Mã,Giảng Võ,21.0316,105.8227,,\"" + chain + "\",https://facebook.com/n1\n"
                + "Quán Nhập 2 " + s + ",2 Kim Mã,Giảng Võ,21.0317,105.8228,024 3826 1234,\"" + chain.toUpperCase() + "\",\n"
                + "Quán Nhập 3 " + s + ",3 Kim Mã,,,,,Lici Music Box,\n";

        String body = mvc.perform(csv(csv, false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created.length()").value(3))
                .andExpect(jsonPath("$.created[0].newChain").value(true))
                .andExpect(jsonPath("$.created[2].newChain").value(false))
                .andReturn().getResponse().getContentAsString();
        List<String> slugs = JsonPath.read(body, "$.created[*].slug");

        String chainSlug = "chuoi-moi-" + s.toLowerCase();
        mvc.perform(get("/api/chains/" + chainSlug))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venues.length()").value(2));
        mvc.perform(get("/api/venues/" + slugs.get(0)))
                .andExpect(jsonPath("$.fanpageUrl").value("https://facebook.com/n1"));
        mvc.perform(get("/api/venues/" + slugs.get(2)))
                .andExpect(jsonPath("$.chain.slug").value("lici"));
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE action = 'VENUE_IMPORTED' AND jsonb_exists(after->'slugs', ?)")
                .param(slugs.get(0)).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void importRejectsMissingHeaderAndBadEncoding() throws Exception {
        mvc.perform(csv("Quán A,1 Phố Huế\n", true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CSV_HEADER"));
        MockMultipartFile latin1 = new MockMultipartFile("file", "v.csv", "text/csv",
                "name\nQuán".getBytes(StandardCharsets.ISO_8859_1));
        mvc.perform(auth(multipart("/api/admin/venues/import").file(latin1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CSV_ENCODING"));
    }

    // ---------------------------------------------------------------- helpers

    private long createVenue(String name, double lat, double lng) throws Exception {
        String body = mvc.perform(auth(json(post("/api/admin/venues"), """
                {"name": "%s", "lat": %s, "lng": %s}""".formatted(name, lat, lng))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private static String form(String name, Double lat, Double lng, String status, int version) {
        return """
                {"name": "%s", "lat": %s, "lng": %s, "status": "%s", "dataVersion": %d}"""
                .formatted(name, lat, lng, status, version);
    }

    private MockMultipartHttpServletRequestBuilder csv(String content, boolean dryRun) {
        MockMultipartFile file = new MockMultipartFile("file", "venues.csv", "text/csv",
                content.getBytes(StandardCharsets.UTF_8));
        return auth(multipart("/api/admin/venues/import").file(file).param("dryRun", String.valueOf(dryRun)));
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

    private long venueCount() {
        return jdbc.sql("SELECT count(*) FROM venues").query(Long.class).single();
    }

    private long auditCount(String action, long entityId) {
        return jdbc.sql("SELECT count(*) FROM audit_log WHERE action = ? AND entity_id = ?")
                .params(action, entityId).query(Long.class).single();
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 6);
    }
}
