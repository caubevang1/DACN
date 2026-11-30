package vn.musicbox.worker;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import vn.musicbox.TestcontainersConfiguration;

/** Kết nối bằng chủ lược đồ để test dựng dữ liệu mà role worker không được ghi. */
final class WorkerSupport {

    private WorkerSupport() {
    }

    static JdbcClient owner(PostgreSQLContainer postgres) {
        return JdbcClient.create(new DriverManagerDataSource(postgres.getJdbcUrl(), TestcontainersConfiguration.OWNER,
                TestcontainersConfiguration.OWNER_PASSWORD));
    }
}
