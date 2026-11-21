package vn.musicbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.zaxxer.hikari.HikariDataSource;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "spring.flyway.user=" + TestcontainersConfiguration.OWNER,
        "spring.flyway.password=" + TestcontainersConfiguration.OWNER_PASSWORD
})
@AutoConfigureMockMvc
@ActiveProfiles("api")
class MusicboxApplicationTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    DataSource dataSource;

    @Test
    void flywayCreatesAllTables() {
        long tables = jdbc.sql("""
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
                  AND table_name NOT IN ('spatial_ref_sys', 'flyway_schema_history')
                """).query(Long.class).single();
        assertThat(tables).isEqualTo(19);
    }

    @Test
    void healthIsPublicAndReportsDatabase() throws Exception {
        mvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.db.status").value("UP"));
    }

    @Test
    void otherEndpointsRequireLogin() throws Exception {
        mvc.perform(get("/api/venues")).andExpect(status().isForbidden());
    }

    @Test
    void workerRoleCannotWriteOfficialData() throws SQLException {
        String url = ((HikariDataSource) dataSource).getJdbcUrl();
        try (Connection c = DriverManager.getConnection(url, "musicbox_worker", "worker_dev");
             Statement st = c.createStatement()) {
            // được phép: tạo tác vụ
            st.executeUpdate("INSERT INTO jobs (type) VALUES ('extract_price')");
            // không được phép: ghi bảng giá chính thức
            assertThatThrownBy(() -> st.executeUpdate(
                    "INSERT INTO price_lists (venue_id, origin, confirmed_at) VALUES (1, 'AI', current_date)"))
                    .hasMessageContaining("permission denied");
        }
    }
}
