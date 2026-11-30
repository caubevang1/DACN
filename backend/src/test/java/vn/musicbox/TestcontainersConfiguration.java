package vn.musicbox;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** PostgreSQL + PostGIS giống môi trường thật; tạo sẵn hai role trước khi Flyway chạy V1. */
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

    /** Thay đồng hồ hệ thống để test đặt được "bây giờ" (giờ mở cửa, hạn sự kiện, bảng giá cũ). */
    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }

    /** Thay kho S3 bằng bản trong bộ nhớ. */
    @Bean
    @Primary
    InMemoryFileStorage inMemoryFileStorage() {
        return new InMemoryFileStorage();
    }
}
