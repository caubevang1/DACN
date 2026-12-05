package vn.musicbox.booking.service;

import java.text.NumberFormat;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.musicbox.booking.repository.BookingRepository;
import vn.musicbox.booking.repository.BookingRepository.BookingRow;
import vn.musicbox.notification.service.Notifier;

/**
 * Time-driven booking changes and the notifications of every status change. Shared by the API server and the
 * worker; methods run in the caller's transaction.
 */
@Component
public class BookingLifecycle {

    /** How long a new booking waits for the owner. */
    public static final Duration HOLD = Duration.ofMinutes(15);
    /** When the owner is reminded of a booking still pending. */
    public static final Duration REMIND_AFTER = Duration.ofMinutes(10);
    public static final String CUSTOMER_LINK = "/booking";

    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    private final JdbcClient jdbc;
    private final BookingRepository repo;
    private final Notifier notifier;
    private final ZoneId zone;

    public BookingLifecycle(JdbcClient jdbc, BookingRepository repo, Notifier notifier, Clock clock) {
        this.jdbc = jdbc;
        this.repo = repo;
        this.notifier = notifier;
        this.zone = clock.getZone();
    }

    // ---------------------------------------------------------------- time-driven

    /**
     * Cancels pending bookings past {@code expires_at} (reason EXPIRED) and tells both sides.
     * {@code roomId} limits it to one room (before inserting a booking there), null for all.
     */
    public int expireOverdue(OffsetDateTime now, Long roomId) {
        List<Long> ids = jdbc.sql("""
                SELECT id FROM bookings
                WHERE status = 'PENDING' AND expires_at <= :now AND (CAST(:room AS bigint) IS NULL OR room_id = :room)
                ORDER BY id
                FOR UPDATE SKIP LOCKED
                """)
                .param("now", now).param("room", roomId)
                .query(Long.class).list();
        for (long id : ids) {
            repo.setStatus(id, "CANCELLED", "EXPIRED");
            BookingRow b = repo.find(id).orElseThrow();
            customer(b, Notifier.BOOKING_CANCELLED, "Đơn " + describe(b) + " tại " + b.venueName()
                    + " đã tự hủy vì quán chưa xác nhận trong " + HOLD.toMinutes() + " phút. Bạn có thể đặt lại.");
            owner(b, Notifier.BOOKING_CANCELLED, "Đơn " + describe(b) + " của " + customerOf(b)
                    + " đã tự hủy vì chưa được xác nhận trong " + HOLD.toMinutes() + " phút.");
        }
        return ids.size();
    }

    /** Confirmed bookings whose end has passed become COMPLETED (no notification). */
    public int completeFinished(OffsetDateTime now) {
        return jdbc.sql("UPDATE bookings SET status = 'COMPLETED' WHERE status = 'CONFIRMED' AND upper(period) <= ?")
                .param(now).update();
    }

    /** One reminder to the owner for each booking pending for {@link #REMIND_AFTER}. */
    public int remindOwners(OffsetDateTime now) {
        List<Long> ids = jdbc.sql("""
                SELECT b.id FROM bookings b
                WHERE b.status = 'PENDING' AND b.expires_at > :now AND b.created_at <= :due
                  AND NOT EXISTS (SELECT 1 FROM notifications n
                                  WHERE n.booking_id = b.id AND n.type = 'BOOKING_REMINDER')
                ORDER BY b.id
                """)
                .param("now", now).param("due", now.minus(REMIND_AFTER))
                .query(Long.class).list();
        int sent = 0;
        for (long id : ids) {
            BookingRow b = repo.find(id).orElseThrow();
            long left = Math.max(1, Duration.between(now, b.expiresAt()).toMinutes());
            if (owner(b, Notifier.BOOKING_REMINDER, "Nhắc: đơn " + describe(b) + " của " + customerOf(b)
                    + " đang chờ bạn xác nhận, còn khoảng " + left + " phút trước khi tự hủy.")) {
                sent++;
            }
        }
        return sent;
    }

    // ---------------------------------------------------------------- notices

    public void created(BookingRow b) {
        owner(b, Notifier.NEW_BOOKING, "Đơn mới: " + describe(b) + ", " + money(b.priceTotal()) + ". Khách: "
                + customerOf(b) + (b.contactPhone() != null ? " – " + b.contactPhone() : "")
                + ". Vui lòng xác nhận trong " + HOLD.toMinutes() + " phút, quá hạn đơn tự hủy.");
    }

    public void confirmed(BookingRow b) {
        customer(b, Notifier.BOOKING_CONFIRMED, b.venueName() + " đã xác nhận đơn " + describe(b) + ", "
                + money(b.priceTotal()) + ". Hẹn gặp bạn!");
    }

    public void rejected(BookingRow b) {
        customer(b, Notifier.BOOKING_CANCELLED, b.venueName() + " đã từ chối đơn " + describe(b)
                + ". Bạn có thể chọn khung giờ khác.");
    }

    public void cancelledByOwner(BookingRow b) {
        customer(b, Notifier.BOOKING_CANCELLED, b.venueName() + " đã hủy đơn " + describe(b)
                + ". Liên hệ quán nếu bạn cần thêm thông tin.");
    }

    public void cancelledByCustomer(BookingRow b) {
        owner(b, Notifier.BOOKING_CANCELLED, customerOf(b) + " đã hủy đơn " + describe(b) + ".");
    }

    public void extended(BookingRow b) {
        customer(b, Notifier.OTHER, b.venueName() + " đã gia hạn đơn của bạn: " + describe(b) + ", tổng mới "
                + money(b.priceTotal()) + ".");
    }

    // ---------------------------------------------------------------- text

    /** "Phòng 2 (Couple box), 19:00–21:00 ngày 12/12". */
    public String describe(BookingRow b) {
        LocalDateTime start = local(b.start());
        LocalDateTime end = local(b.end());
        return b.roomName() + " (" + b.roomType() + "), " + start.format(HHMM) + "–" + end.format(HHMM) + " ngày "
                + start.format(DAY);
    }

    public static String money(Integer vnd) {
        return vnd == null ? "chưa có giá" : NumberFormat.getIntegerInstance(Locale.of("vi", "VN")).format(vnd) + "đ";
    }

    private static String customerOf(BookingRow b) {
        return b.customerName() != null ? b.customerName() : "khách";
    }

    private LocalDateTime local(OffsetDateTime t) {
        return t.atZoneSameInstant(zone).toLocalDateTime();
    }

    /** Owner page of the booking's business day. */
    public String ownerLink(BookingRow b) {
        LocalDate day = BookingGrid.businessDate(repo.hours(b.venueId()), local(b.start()));
        return "/owner/venues/" + b.venueId() + "/schedule?date=" + day;
    }

    private void customer(BookingRow b, String type, String text) {
        if (b.userId() != null) {
            notifier.notify(b.userId(), type, text, b.id(), null, CUSTOMER_LINK);
        }
    }

    private boolean owner(BookingRow b, String type, String text) {
        if (b.ownerId() == null) {
            return false;
        }
        notifier.notify(b.ownerId(), type, text, b.id(), null, ownerLink(b));
        return true;
    }
}
