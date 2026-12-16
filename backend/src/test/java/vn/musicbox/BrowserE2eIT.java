package vn.musicbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

/** Opt in with -Dtest=BrowserE2eIT. A real HTTP API on a disposable, seeded PostGIS. */
@ApiIntegrationTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {"server.address=127.0.0.1", "musicbox.auth.cookie-secure=false"})
class BrowserE2eIT {

    @Test
    void runPlaywright(@LocalServerPort int port, @Autowired JdbcClient jdbc) throws Exception {
        long venue = jdbc.sql("SELECT id FROM venues WHERE slug = 'music-box-mau-cau-giay'")
                .query(Long.class).single();
        LocalDate day = LocalDate.now(MutableClock.ZONE).plusDays(2);
        jdbc.sql("""
                INSERT INTO proposals (venue_id, target_type, content, confidence, model, prompt_version,
                                       input_hash, base_version)
                SELECT id, 'EVENT', jsonb_build_object('type','OTHER','title','E2E Music Night',
                       'startDate', CAST(? AS date), 'endDate', CAST(? AS date)), 0.72, 'fixture', 'v1',
                       'browser-event', data_version FROM venues WHERE id = ?
                """).params(day, day.plusDays(1), venue).update();

        ProcessBuilder runner = new ProcessBuilder("node", "node_modules/@playwright/test/cli.js", "test")
                .directory(Path.of("../frontend").toFile()).redirectErrorStream(true);
        runner.environment().put("BACKEND_URL", "http://127.0.0.1:" + port);
        runner.environment().put("E2E_VENUE", Long.toString(venue));
        runner.environment().put("E2E_DAY", day.toString());
        Process process = runner.start();
        try (var log = process.inputReader(java.nio.charset.StandardCharsets.UTF_8)) {
            log.lines().forEach(System.out::println);
        }
        assertThat(process.waitFor()).as("Playwright exit code").isZero();
        assertThat(jdbc.sql("SELECT status FROM proposals WHERE input_hash = 'browser-event'")
                .query(String.class).single()).isEqualTo("APPROVED");
    }
}
