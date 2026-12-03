package vn.musicbox.worker;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import vn.musicbox.TestcontainersConfiguration;

/** Owner connection so tests can set up data the worker role cannot write. */
final class WorkerSupport {

    private WorkerSupport() {
    }

    static JdbcClient owner(PostgreSQLContainer postgres) {
        return JdbcClient.create(new DriverManagerDataSource(postgres.getJdbcUrl(), TestcontainersConfiguration.OWNER,
                TestcontainersConfiguration.OWNER_PASSWORD));
    }
}
