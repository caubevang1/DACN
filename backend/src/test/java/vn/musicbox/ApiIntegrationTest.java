package vn.musicbox;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AliasFor;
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
        "musicbox.auth.jwt-secret=dGVzdC1zZWNyZXQtZm9yLWp3dC1zaWduaW5nLTMyLWJ5dGVz",
        // the app also reads ../.env: keep tests independent of the developer's keys
        "GEMINI_API_KEY=", "VAPID_PUBLIC_KEY=", "VAPID_PRIVATE_KEY=", "TELEGRAM_BOT_TOKEN=",
        "TELEGRAM_BOT_USERNAME=", "SMTP_HOST=", "APIFY_TOKEN=",
        "spring.ai.model.chat=none",       // the model is a fake (TestcontainersConfiguration)
        "musicbox.search.ai-timeout=300ms"
})
@AutoConfigureMockMvc
@ActiveProfiles("api")
public @interface ApiIntegrationTest {
    @AliasFor(annotation = SpringBootTest.class, attribute = "webEnvironment")
    SpringBootTest.WebEnvironment webEnvironment() default SpringBootTest.WebEnvironment.MOCK;
}
