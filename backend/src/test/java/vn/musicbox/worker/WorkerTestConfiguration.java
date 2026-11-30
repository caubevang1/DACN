package vn.musicbox.worker;

import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import vn.musicbox.InMemoryFileStorage;
import vn.musicbox.MutableClock;
import vn.musicbox.TestcontainersConfiguration;

/**
 * Worker trên PostGIS riêng, kết nối bằng role musicbox_worker thật (Flyway chạy bằng chủ lược đồ),
 * nên test kiểm tra luôn quyền: worker không ghi được dữ liệu chính thức.
 * Mô hình AI, kho tệp, geocoder là bản giả.
 */
@TestConfiguration(proxyBeanMethods = false)
public class WorkerTestConfiguration {

    public static final String WORKER = "musicbox_worker";
    public static final String WORKER_PASSWORD = "worker_dev";

    @Bean
    PostgreSQLContainer workerPostgres() {
        return new PostgreSQLContainer(DockerImageName.parse("postgis/postgis:16-3.4")
                .asCompatibleSubstituteFor("postgres"))
                .withDatabaseName("musicbox")
                .withUsername(TestcontainersConfiguration.OWNER)
                .withPassword(TestcontainersConfiguration.OWNER_PASSWORD)
                .withInitScript("db/test-roles.sql");
    }

    @Bean
    JdbcConnectionDetails workerConnection(PostgreSQLContainer postgres) {
        return new JdbcConnectionDetails() {
            @Override
            public String getUsername() {
                return WORKER;
            }

            @Override
            public String getPassword() {
                return WORKER_PASSWORD;
            }

            @Override
            public String getJdbcUrl() {
                return postgres.getJdbcUrl();
            }
        };
    }

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }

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

    @Bean
    @Primary
    FakeGeocoder fakeGeocoder() {
        return new FakeGeocoder();
    }

    @Bean
    TestJobHandler testJobHandler() {
        return new TestJobHandler();
    }
}
