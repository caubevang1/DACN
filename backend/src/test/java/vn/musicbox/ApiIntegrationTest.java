package vn.musicbox;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** API-profile integration tests on real PostGIS (Testcontainers). Shared so all classes reuse one context and container. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "spring.flyway.user=" + TestcontainersConfiguration.OWNER,
        "spring.flyway.password=" + TestcontainersConfiguration.OWNER_PASSWORD,
        // load the survey and demo seeds like the dev profile
        "spring.flyway.locations=classpath:db/migration,filesystem:../database/seed",
        "musicbox.auth.jwt-secret=dGVzdC1zZWNyZXQtZm9yLWp3dC1zaWduaW5nLTMyLWJ5dGVz"
})
@AutoConfigureMockMvc
@ActiveProfiles("api")
public @interface ApiIntegrationTest {
}
