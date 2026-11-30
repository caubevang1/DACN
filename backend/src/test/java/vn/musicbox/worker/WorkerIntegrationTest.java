package vn.musicbox.worker;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import vn.musicbox.TestcontainersConfiguration;

/** Test tích hợp profile worker; các lớp test dùng chung một context và một container. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import(WorkerTestConfiguration.class)
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.flyway.user=" + TestcontainersConfiguration.OWNER,
        "spring.flyway.password=" + TestcontainersConfiguration.OWNER_PASSWORD,
        "spring.flyway.locations=classpath:db/migration,filesystem:../database/seed",
        "spring.ai.model.chat=none",
        "musicbox.worker.enabled=false"     // test tự gọi JobRunner.runPending()
})
@ActiveProfiles("worker")
public @interface WorkerIntegrationTest {
}
