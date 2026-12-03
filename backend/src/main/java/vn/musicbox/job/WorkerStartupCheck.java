package vn.musicbox.job;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Fails fast if the worker connects with a role that can write official data. */
@Component
@Profile("worker")
class WorkerStartupCheck implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(WorkerStartupCheck.class);

    private final JdbcClient jdbc;

    WorkerStartupCheck(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        String user = jdbc.sql("SELECT current_user").query(String.class).single();
        boolean canWriteOfficial = jdbc.sql("SELECT has_table_privilege('price_lists', 'INSERT')")
                .query(Boolean.class).single();
        if (canWriteOfficial) {
            throw new IllegalStateException("Worker role '" + user
                    + "' can write official data; use musicbox_worker");
        }
        long venues = jdbc.sql("SELECT count(*) FROM venues").query(Long.class).single();
        log.info("Worker ready: role {}, {} venues readable, no write access to official data", user, venues);
    }
}
