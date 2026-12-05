package vn.musicbox.booking.worker;

import java.time.Clock;
import java.time.OffsetDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import vn.musicbox.booking.service.BookingLifecycle;
import vn.musicbox.job.Job;
import vn.musicbox.job.JobHandler;
import vn.musicbox.job.JobTypes;

/**
 * Every minute: pending bookings past their 15-minute hold are cancelled (EXPIRED), confirmed bookings past their
 * end are completed, owners are reminded of bookings pending for 10 minutes.
 * The worker may only change {@code bookings.status} and {@code cancel_reason}.
 */
@Component
@Profile("worker")
public class BookingTickHandler implements JobHandler {

    private static final Logger log = LoggerFactory.getLogger(BookingTickHandler.class);

    private final BookingLifecycle lifecycle;
    private final TransactionTemplate tx;
    private final Clock clock;

    public BookingTickHandler(BookingLifecycle lifecycle, TransactionTemplate tx, Clock clock) {
        this.lifecycle = lifecycle;
        this.tx = tx;
        this.clock = clock;
    }

    @Override
    public String type() {
        return JobTypes.BOOKING_TICK;
    }

    @Override
    public void handle(Job job) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        int[] counts = tx.execute(s -> new int[] {
                lifecycle.expireOverdue(now, null),
                lifecycle.completeFinished(now),
                lifecycle.remindOwners(now) });
        if (counts[0] + counts[1] + counts[2] > 0) {
            log.info("Booking tick: {} expired, {} completed, {} reminders", counts[0], counts[1], counts[2]);
        }
    }
}
