package vn.musicbox.worker;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import vn.musicbox.TestcontainersConfiguration;

/** Worker-profile integration tests; classes share one context and container. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import(WorkerTestConfiguration.class)
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.flyway.user=" + TestcontainersConfiguration.OWNER,
        "spring.flyway.password=" + TestcontainersConfiguration.OWNER_PASSWORD,
        "spring.flyway.locations=classpath:db/migration,filesystem:../database/seed",
        // the app also reads ../.env: keep tests independent of the developer's keys
        "GEMINI_API_KEY=", "VAPID_PUBLIC_KEY=", "VAPID_PRIVATE_KEY=", "TELEGRAM_BOT_TOKEN=",
        "TELEGRAM_BOT_USERNAME=", "SMTP_HOST=", "APIFY_TOKEN=",
        "spring.ai.model.chat=none",
        "musicbox.worker.enabled=false"     // tests call JobRunner.runPending() themselves
})
@ActiveProfiles("worker")
public @interface WorkerIntegrationTest {
}
