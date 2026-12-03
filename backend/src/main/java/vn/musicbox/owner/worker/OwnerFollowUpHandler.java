package vn.musicbox.owner.worker;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import vn.musicbox.job.Job;
import vn.musicbox.job.JobHandler;
import vn.musicbox.job.JobTypes;
import vn.musicbox.notification.service.Notifier;

/**
 * Proposals awaiting the owner: one reminder after 3 days, moved to the admin queue (PENDING) after 7 days.
 * The worker may only change {@code status} and {@code reminded_at}, never approve.
 */
@Component
@Profile("worker")
public class OwnerFollowUpHandler implements JobHandler {

    public static final Duration REMIND_AFTER = Duration.ofDays(3);
    public static final Duration ESCALATE_AFTER = Duration.ofDays(7);
    private static final Logger log = LoggerFactory.getLogger(OwnerFollowUpHandler.class);

    private final JdbcClient jdbc;
    private final Notifier notifier;
    private final TransactionTemplate tx;
    private final Clock clock;

    public OwnerFollowUpHandler(JdbcClient jdbc, Notifier notifier, TransactionTemplate tx, Clock clock) {
        this.jdbc = jdbc;
        this.notifier = notifier;
        this.tx = tx;
        this.clock = clock;
    }

    @Override
    public String type() {
        return JobTypes.OWNER_FOLLOW_UP;
    }

    record Due(long venueId, String venueName, long ownerId, long count) {
    }

    @Override
    public void handle(Job job) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        tx.executeWithoutResult(s -> {
            int escalated = jdbc.sql("""
                    UPDATE proposals SET status = 'PENDING'
                    WHERE status = 'AWAITING_OWNER' AND created_at <= ?
                    """)
                    .param(now.minus(ESCALATE_AFTER)).update();

            List<Due> due = jdbc.sql("""
                    SELECT v.id, v.name, v.owner_id, count(*) AS n
                    FROM proposals p JOIN venues v ON v.id = p.venue_id
                    WHERE p.status = 'AWAITING_OWNER' AND p.reminded_at IS NULL AND p.created_at <= ?
                      AND v.owner_id IS NOT NULL
                    GROUP BY v.id, v.name, v.owner_id
                    """)
                    .param(now.minus(REMIND_AFTER))
                    .query((rs, i) -> new Due(rs.getLong("id"), rs.getString("name"), rs.getLong("owner_id"),
                            rs.getLong("n")))
                    .list();
            for (Due d : due) {
                jdbc.sql("""
                        UPDATE proposals SET reminded_at = ?
                        WHERE venue_id = ? AND status = 'AWAITING_OWNER' AND reminded_at IS NULL AND created_at <= ?
                        """)
                        .params(now, d.venueId(), now.minus(REMIND_AFTER)).update();
                notifier.notify(d.ownerId(), Notifier.CHANGES_TO_CONFIRM,
                        "Nhắc lại: quán " + d.venueName() + " còn " + d.count()
                                + " mục thay đổi chờ bạn xác nhận. Sau 7 ngày kể từ khi gửi bài, các thay đổi này sẽ "
                                + "chuyển cho quản trị viên duyệt.",
                        null, "/owner/venues/" + d.venueId() + "/confirm");
            }
            if (escalated > 0 || !due.isEmpty()) {
                log.info("Owner follow-up: {} reminders, {} proposals moved to the admin queue", due.size(), escalated);
            }
        });
    }
}
