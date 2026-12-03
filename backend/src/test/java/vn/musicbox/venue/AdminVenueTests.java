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
                .andExpect(jsonPath("$.errors[*].line", org.hamcrest.Matchers.contains(3, 4)))
                .andExpect(jsonPath("$.skipped[*].line", org.hamcrest.Matchers.contains(5, 6)));
        assertThat(venueCount()).isEqualTo(before);

        // real import with errors: 400, nothing written
        mvc.perform(csv(csv, false)).andExpect(status().isBadRequest());
        assertThat(venueCount()).isEqualTo(before);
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
