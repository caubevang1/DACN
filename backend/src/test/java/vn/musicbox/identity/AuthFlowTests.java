package vn.musicbox.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;
import vn.musicbox.ApiIntegrationTest;
import vn.musicbox.identity.controller.RefreshCookie;

@ApiIntegrationTest
class AuthFlowTests {

    private static final String PASSWORD = "matkhau123";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    // ---------------------------------------------------------------- register, login

    @Test
    void registerReturnsAccessTokenAndHttpOnlyRefreshCookie() throws Exception {
        String email = uniqueEmail();
        MockHttpServletResponse res = mvc.perform(json(post("/api/auth/register"), """
                {"email": "%s", "password": "%s", "displayName": "Nam", "phone": "0912345678"}
                """.formatted(email, PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(jsonPath("$.user.role").value("USER"))
                .andExpect(jsonPath("$.user.owner").value(false))
                .andReturn().getResponse();

        String setCookie = res.getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).contains(RefreshCookie.NAME + "=", "HttpOnly", "SameSite=Strict", "Path=/api/auth");
        // only the hash is stored, never the raw token
        String raw = cookieValue(res);
        long stored = jdbc.sql("SELECT count(*) FROM refresh_tokens WHERE token_hash = ?")
                .param(raw).query(Long.class).single();
        assertThat(stored).isZero();
    }

    @Test
    void duplicateEmailIgnoringCaseIsRejected() throws Exception {
        String email = uniqueEmail();
        register(email);
        mvc.perform(json(post("/api/auth/register"), """
                {"email": "%s", "password": "%s", "displayName": "Khác"}
                """.formatted(email.toUpperCase(), PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
    }

    @Test
    void invalidInputReturnsFieldErrors() throws Exception {
        mvc.perform(json(post("/api/auth/register"), """
                {"email": "khong-phai-email", "password": "ngan", "displayName": "", "phone": "123"}
                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.email").value("Email không hợp lệ"))
                .andExpect(jsonPath("$.errors.password").exists())
                .andExpect(jsonPath("$.errors.displayName").exists())
                .andExpect(jsonPath("$.errors.phone").value("Số điện thoại không hợp lệ"));
    }

    @Test
    void wrongPasswordAndUnknownEmailGiveSameError() throws Exception {
        String email = uniqueEmail();
        register(email);
        mvc.perform(json(post("/api/auth/login"), """
                {"email": "%s", "password": "sai-mat-khau"}""".formatted(email)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        mvc.perform(json(post("/api/auth/login"), """
                {"email": "%s", "password": "%s"}""".formatted(uniqueEmail(), PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    // ---------------------------------------------------------------- token

    @Test
    void protectedEndpointNeedsValidAccessToken() throws Exception {
        Session s = register(uniqueEmail());
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer khong-hop-le"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + s.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(s.email()));
    }

    /** Done criterion: login, call a protected API, logout, then the old refresh token is rejected. */
    @Test
    void refreshRotatesTokenAndLogoutRevokesIt() throws Exception {
        Session s = register(uniqueEmail());

        MockHttpServletResponse refreshed = mvc.perform(post("/api/auth/refresh")
                        .cookie(new Cookie(RefreshCookie.NAME, s.refresh())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn().getResponse();
        String newRefresh = cookieValue(refreshed);
        assertThat(newRefresh).isNotEqualTo(s.refresh());

        // old token was replaced: within the grace period it is only "just rotated", no global logout
        mvc.perform(post("/api/auth/refresh").cookie(new Cookie(RefreshCookie.NAME, s.refresh())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_ROTATED"));

        mvc.perform(post("/api/auth/logout").cookie(new Cookie(RefreshCookie.NAME, newRefresh)))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));

        mvc.perform(post("/api/auth/refresh").cookie(new Cookie(RefreshCookie.NAME, newRefresh)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_REVOKED"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));
        long active = jdbc.sql("SELECT count(*) FROM refresh_tokens t JOIN users u ON u.id = t.user_id "
                + "WHERE u.email = ? AND t.revoked_at IS NULL").param(s.email()).query(Long.class).single();
        assertThat(active).isZero();
    }

    @Test
    void reusingOldTokenAfterGraceRevokesAllSessions() throws Exception {
        Session s = register(uniqueEmail());
        String newRefresh = cookieValue(mvc.perform(post("/api/auth/refresh")
                .cookie(new Cookie(RefreshCookie.NAME, s.refresh()))).andReturn().getResponse());
        // simulate a stolen old token reused 5 minutes later
        jdbc.sql("UPDATE refresh_tokens SET revoked_at = now() - interval '5 minutes' "
                + "WHERE user_id = (SELECT id FROM users WHERE email = ?) AND revoked_at IS NOT NULL")
                .param(s.email()).update();

        mvc.perform(post("/api/auth/refresh").cookie(new Cookie(RefreshCookie.NAME, s.refresh())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_REUSED"));
        // the latest valid session is revoked too
        mvc.perform(post("/api/auth/refresh").cookie(new Cookie(RefreshCookie.NAME, newRefresh)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshWithoutCookieIsRejected() throws Exception {
        mvc.perform(post("/api/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_MISSING"));
    }

    // ---------------------------------------------------------------- profile, password

    @Test
    void updateProfileIsAudited() throws Exception {
        Session s = register(uniqueEmail());
        mvc.perform(json(patch("/api/me"), """
                {"displayName": "Tên mới", "phone": "+84987654321"}""")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Tên mới"))
                .andExpect(jsonPath("$.phone").value("+84987654321"));
        assertThat(auditCount(s.email(), "PROFILE_UPDATED")).isEqualTo(1);
    }

    @Test
    void changePasswordNeedsCurrentPasswordAndSignsOutOtherDevices() throws Exception {
        String email = uniqueEmail();
        Session phone = register(email);
        Session laptop = login(email, PASSWORD);

        mvc.perform(json(post("/api/auth/password"), """
                {"currentPassword": "sai-mat-khau", "newPassword": "matkhaumoi456"}""")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + phone.access())
                        .cookie(new Cookie(RefreshCookie.NAME, phone.refresh())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));

        mvc.perform(json(post("/api/auth/password"), """
                {"currentPassword": "%s", "newPassword": "matkhaumoi456"}""".formatted(PASSWORD))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + phone.access())
                        .cookie(new Cookie(RefreshCookie.NAME, phone.refresh())))
                .andExpect(status().isNoContent());

        // other devices are signed out, the current one can still refresh
        mvc.perform(post("/api/auth/refresh").cookie(new Cookie(RefreshCookie.NAME, laptop.refresh())))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/refresh").cookie(new Cookie(RefreshCookie.NAME, phone.refresh())))
                .andExpect(status().isOk());
        mvc.perform(json(post("/api/auth/login"), """
                {"email": "%s", "password": "matkhaumoi456"}""".formatted(email)))
                .andExpect(status().isOk());
        assertThat(auditCount(email, "PASSWORD_CHANGED")).isEqualTo(1);
    }

    @Test
    void changePasswordRequiresLogin() throws Exception {
        mvc.perform(json(post("/api/auth/password"), """
                {"currentPassword": "a", "newPassword": "matkhaumoi456"}"""))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- authorization

    @Test
    void adminEndpointsNeedAdminRole() throws Exception {
        String email = uniqueEmail();
        Session user = register(email);
        mvc.perform(get("/api/admin/audit-log").header(HttpHeaders.AUTHORIZATION, "Bearer " + user.access()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        jdbc.sql("UPDATE users SET role = 'ADMIN' WHERE email = ?").param(email).update();
        Session admin = login(email, PASSWORD);      // a new role takes effect with a new token
        mvc.perform(get("/api/admin/audit-log").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.access()))
                .andExpect(status().isOk());
    }

    @Test
    void ownerIsDeterminedByVenueOwnership() throws Exception {
        String email = uniqueEmail();
        Session s = register(email);
        mvc.perform(get("/api/owner/venues").header(HttpHeaders.AUTHORIZATION, "Bearer " + s.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        String slug = "quan-thu-" + UUID.randomUUID();
        jdbc.sql("INSERT INTO venues (owner_id, name, slug) SELECT id, 'Quán thử', ? FROM users WHERE email = ?")
                .params(slug, email).update();

        mvc.perform(get("/api/owner/venues").header(HttpHeaders.AUTHORIZATION, "Bearer " + s.access()))
                .andExpect(jsonPath("$[0].slug").value(slug));
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + s.access()))
                .andExpect(jsonPath("$.owner").value(true));
    }

    // ---------------------------------------------------------------- helpers

    private record Session(String email, String access, String refresh) {
    }

    private Session register(String email) throws Exception {
        MockHttpServletResponse res = mvc.perform(json(post("/api/auth/register"), """
                {"email": "%s", "password": "%s", "displayName": "Người thử"}""".formatted(email, PASSWORD)))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return session(email, res);
    }

    private Session login(String email, String password) throws Exception {
        MockHttpServletResponse res = mvc.perform(json(post("/api/auth/login"), """
                {"email": "%s", "password": "%s"}""".formatted(email, password)))
                .andExpect(status().isOk()).andReturn().getResponse();
        return session(email, res);
    }

    private static Session session(String email, MockHttpServletResponse res) throws Exception {
        String access = JsonPath.read(res.getContentAsString(), "$.accessToken");
        return new Session(email, access, cookieValue(res));
    }

    private static String cookieValue(MockHttpServletResponse res) {
        String setCookie = res.getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).startsWith(RefreshCookie.NAME + "=");
        return setCookie.substring(RefreshCookie.NAME.length() + 1, setCookie.indexOf(';'));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, String body) {
        return req.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private long auditCount(String email, String action) {
        return jdbc.sql("SELECT count(*) FROM audit_log a JOIN users u ON u.id = a.actor_id "
                + "WHERE u.email = ? AND a.action = ?").params(email, action).query(Long.class).single();
    }

    private static String uniqueEmail() {
        return "u" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }
}
