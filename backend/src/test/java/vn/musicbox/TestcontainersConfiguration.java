package vn.musicbox;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import vn.musicbox.worker.FakeLlmGateway;

/** PostgreSQL + PostGIS like production; creates both roles before Flyway runs V1. */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    public static final String OWNER = "musicbox";
    public static final String OWNER_PASSWORD = "musicbox_dev";

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgis/postgis:16-3.4")
                .asCompatibleSubstituteFor("postgres"))
                .withDatabaseName("musicbox")
                .withUsername(OWNER)
                .withPassword(OWNER_PASSWORD)
                .withInitScript("db/test-roles.sql");
    }

    /** Replaces the system clock so tests can set "now" (opening hours, event expiry, old price lists). */
    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }

    /** Replaces S3 with the in-memory store. */
    @Bean
    @Primary
    InMemoryFileStorage inMemoryFileStorage() {
        return new InMemoryFileStorage();
    }

    @Bean
    @Primary
    FakeLlmGateway fakeLlmGateway() {
        return new FakeLlmGateway();
    }
}
