package vn.musicbox.admin;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Counts for the admin sidebar badges, read in one query so every admin page needs a single call. */
@RestController
public class AdminSummaryController {

    /** Items waiting for an admin: proposals to review, claim and removal requests, failed jobs. */
    public record AdminSummary(long proposals, long claims, long removals, long failedJobs) {
    }

    private final JdbcClient jdbc;

    public AdminSummaryController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/admin/summary")
    public AdminSummary summary() {
        return jdbc.sql("""
                SELECT (SELECT count(*) FROM proposals WHERE status = 'PENDING') AS proposals,
                       (SELECT count(*) FROM owner_claims WHERE status = 'PENDING') AS claims,
                       (SELECT count(*) FROM removal_requests WHERE status = 'PENDING') AS removals,
                       (SELECT count(*) FROM jobs WHERE status = 'FAILED') AS failed_jobs
                """)
                .query(AdminSummary.class)
                .single();
    }
}
