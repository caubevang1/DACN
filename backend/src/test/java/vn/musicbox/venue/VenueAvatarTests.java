package vn.musicbox.venue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import vn.musicbox.ApiIntegrationTest;
import vn.musicbox.InMemoryFileStorage;

/** Venue avatar: upload by admin or owner, fanpage picture as fallback, public cached image. */
@ApiIntegrationTest
class VenueAvatarTests {

    private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0 };

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    InMemoryFileStorage storage;

    private long ownedVenue;     // Music Box Mẫu, owned by chuquan@example.com
    private String ownedSlug;
    private long otherVenue;     // no owner

    @BeforeEach
    void setUp() {
        jdbc.sql("UPDATE venues SET avatar_key = NULL").update();
        jdbc.sql("UPDATE venue_pages SET avatar_key = NULL, avatar_checked_at = NULL").update();
        ownedVenue = jdbc.sql("""
                SELECT v.id FROM venues v JOIN users u ON u.id = v.owner_id
                WHERE u.email = 'chuquan@example.com' ORDER BY v.id LIMIT 1""").query(Long.class).single();
        ownedSlug = jdbc.sql("SELECT slug FROM venues WHERE id = ?").param(ownedVenue).query(String.class).single();
        otherVenue = jdbc.sql("""
                SELECT id FROM venues WHERE owner_id IS NULL AND status = 'ACTIVE' ORDER BY id LIMIT 1""")
                .query(Long.class).single();
    }

    @Test
    void adminUploadsAndRemovesAnAvatar() throws Exception {
        String admin = token("admin@example.com");
        String body = mvc.perform(as(admin, upload("/api/admin/venues/" + otherVenue + "/avatar", PNG)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("UPLOAD"))
                .andExpect(jsonPath("$.url").value(startsWith("/api/venues/" + otherVenue + "/avatar?v=")))
                .andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.url");
        String key = uploadedKey(otherVenue);
        assertThat(key).startsWith("avatars/").endsWith(".png");
        assertThat(storage.contains(key)).isTrue();
        assertThat(audit("VENUE_AVATAR_SET", otherVenue)).isOne();

        // public, cached for a year, no login needed
        mvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=31536000, public, immutable"))
                .andExpect(content().bytes(PNG));

        // a second upload replaces the file
        mvc.perform(as(admin, upload("/api/admin/venues/" + otherVenue + "/avatar", PNG))).andExpect(status().isOk());
        assertThat(storage.contains(key)).isFalse();

        mvc.perform(as(admin, delete("/api/admin/venues/" + otherVenue + "/avatar")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").doesNotExist());
        assertThat(uploadedKey(otherVenue)).isNull();
        assertThat(audit("VENUE_AVATAR_REMOVED", otherVenue)).isOne();
        mvc.perform(get("/api/venues/" + otherVenue + "/avatar")).andExpect(status().isNotFound());
    }

    @Test
    void onlyImagesAreAccepted() throws Exception {
        String admin = token("admin@example.com");
        mvc.perform(as(admin, upload("/api/admin/venues/" + otherVenue + "/avatar", "<svg/>".getBytes())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGE_TYPE"));
        mvc.perform(as(admin, upload("/api/admin/venues/999999/avatar", PNG))).andExpect(status().isNotFound());
        assertThat(uploadedKey(otherVenue)).isNull();
    }

    @Test
    void ownerManagesOnlyTheirOwnVenue() throws Exception {
        String owner = token("chuquan@example.com");
        mvc.perform(as(owner, upload("/api/owner/venues/" + ownedVenue + "/avatar", PNG)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("UPLOAD"));
        mvc.perform(as(owner, upload("/api/owner/venues/" + otherVenue + "/avatar", PNG)))
                .andExpect(status().isForbidden());
        mvc.perform(as(token("khach@example.com"), upload("/api/admin/venues/" + otherVenue + "/avatar", PNG)))
                .andExpect(status().isForbidden());
        assertThat(uploadedKey(otherVenue)).isNull();
    }

    @Test
    void uploadWinsOverTheFanpagePictureEverywhere() throws Exception {
        long pageVenue = jdbc.sql("""
                SELECT v.id FROM venues v JOIN venue_pages vp ON vp.venue_id = v.id
                WHERE v.status = 'ACTIVE' ORDER BY v.id LIMIT 1""").query(Long.class).single();
        String slug = jdbc.sql("SELECT slug FROM venues WHERE id = ?").param(pageVenue).query(String.class).single();
        storage.put("avatars/fanpage1.jpg", new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1 }, "image/jpeg");
        jdbc.sql("UPDATE venue_pages SET avatar_key = 'avatars/fanpage1.jpg' WHERE venue_id = ?").param(pageVenue).update();

        String fanpageUrl = "/api/venues/" + pageVenue + "/avatar?v=fanpage1";
        mvc.perform(get("/api/venues/" + slug)).andExpect(jsonPath("$.avatarUrl").value(fanpageUrl));
        mvc.perform(get("/api/venues?q=" + slug.replace('-', ' ') + "&size=50"))
                .andExpect(jsonPath("$.items[?(@.id == " + pageVenue + ")].avatarUrl").value(fanpageUrl));

        String admin = token("admin@example.com");
        mvc.perform(as(admin, upload("/api/admin/venues/" + pageVenue + "/avatar", PNG))).andExpect(status().isOk());
        mvc.perform(get("/api/venues/" + slug))
                .andExpect(jsonPath("$.avatarUrl").value(startsWith("/api/venues/" + pageVenue + "/avatar?v=")))
                .andExpect(jsonPath("$.avatarUrl").value(not(fanpageUrl)));
        mvc.perform(as(admin, get("/api/admin/venues/" + pageVenue)))
                .andExpect(jsonPath("$.avatar.source").value("UPLOAD"));

        // removing the upload shows the fanpage picture again
        mvc.perform(as(admin, delete("/api/admin/venues/" + pageVenue + "/avatar")))
                .andExpect(jsonPath("$.source").value("FANPAGE"))
                .andExpect(jsonPath("$.url").value(fanpageUrl));
        mvc.perform(get("/api/venues/" + slug)).andExpect(jsonPath("$.avatarUrl").value(fanpageUrl));
        mvc.perform(get("/api/venues/" + ownedSlug)).andExpect(jsonPath("$.avatarUrl").doesNotExist());
    }

    @Test
    void newFanpageUrlDropsTheOldPictureAndFetchesTheNewOne() throws Exception {
        String admin = token("admin@example.com");
        String view = mvc.perform(as(admin, get("/api/admin/venues/" + otherVenue))).andReturn().getResponse()
                .getContentAsString();
        int version = JsonPath.read(view, "$.dataVersion");
        String name = JsonPath.read(view, "$.name");
        jdbc.sql("DELETE FROM jobs WHERE type = 'page_avatar'").update();
        jdbc.sql("""
                INSERT INTO venue_pages (venue_id, page_url, avatar_key) VALUES (?, 'https://www.facebook.com/old', 'avatars/old.jpg')
                ON CONFLICT (venue_id) DO UPDATE SET page_url = EXCLUDED.page_url, avatar_key = EXCLUDED.avatar_key
                """).param(otherVenue).update();
        storage.put("avatars/old.jpg", PNG, "image/png");

        mvc.perform(as(admin, put("/api/admin/venues/" + otherVenue).contentType(MediaType.APPLICATION_JSON).content("""
                {"name": "%s", "status": "ACTIVE", "fanpageUrl": "https://www.facebook.com/new",
                 "minBookingMinutes": 60, "dataVersion": %d}""".formatted(name, version))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatar.url").doesNotExist());
        assertThat(storage.contains("avatars/old.jpg")).isFalse();
        assertThat(jdbc.sql("SELECT count(*) FROM jobs WHERE type = 'page_avatar'").query(Long.class).single()).isOne();
    }

    private static MockMultipartHttpServletRequestBuilder upload(String path, byte[] bytes) {
        return multipart(HttpMethod.PUT, path).file(new MockMultipartFile("file", "a.png", "image/png", bytes));
    }

    private <B extends AbstractMockHttpServletRequestBuilder<B>> B as(String token, B req) {
        return req.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private String token(String email) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"email": "%s", "password": "matkhau123"}""".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private String uploadedKey(long venueId) {
        return jdbc.sql("SELECT avatar_key FROM venues WHERE id = ?").param(venueId).query(String.class)
                .optional().orElse(null);
    }

    private long audit(String action, long venueId) {
        return jdbc.sql("SELECT count(*) FROM audit_log WHERE action = ? AND entity_id = ?")
                .params(action, venueId).query(Long.class).single();
    }
}
