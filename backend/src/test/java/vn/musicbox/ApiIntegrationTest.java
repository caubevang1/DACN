package vn.musicbox;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Test tích hợp profile api trên PostGIS thật (Testcontainers).
 * Mọi lớp test dùng chung annotation này để chia sẻ một context và một container.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "spring.flyway.user=" + TestcontainersConfiguration.OWNER,
        "spring.flyway.password=" + TestcontainersConfiguration.OWNER_PASSWORD,
        "musicbox.auth.jwt-secret=dGVzdC1zZWNyZXQtZm9yLWp3dC1zaWduaW5nLTMyLWJ5dGVz"
})
@AutoConfigureMockMvc
@ActiveProfiles("api")
public @interface ApiIntegrationTest {
}
