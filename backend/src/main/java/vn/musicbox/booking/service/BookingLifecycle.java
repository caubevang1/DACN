package vn.musicbox.booking.service;

import java.text.NumberFormat;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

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
     * Cancels pending bookings past {@code expires_at} (reason EXPIRED) and tells both sides, once per request.
     * {@code roomId} limits it to the requests holding that room (before inserting a booking there), null for all.
     */
    public int expireOverdue(OffsetDateTime now, Long roomId) {
        List<Long> ids = jdbc.sql("""
                SELECT id FROM bookings
                WHERE status = 'PENDING' AND expires_at <= :now
                  AND (CAST(:room AS bigint) IS NULL OR room_id = :room
                       OR request_id IN (SELECT request_id FROM bookings
                                         WHERE room_id = :room AND status = 'PENDING' AND expires_at <= :now))
                ORDER BY id
                FOR UPDATE SKIP LOCKED
                """)
                .param("now", now).param("room", roomId)
                .query(Long.class).list();
        List<BookingRow> expired = new ArrayList<>();
        for (long id : ids) {
            repo.setStatus(id, "CANCELLED", "EXPIRED");
            expired.add(repo.find(id).orElseThrow());
        }
        for (List<BookingRow> request : byRequest(expired)) {
            BookingRow b = request.getFirst();
            customer(request, Notifier.BOOKING_CANCELLED, "Đơn " + describe(request) + " tại " + b.venueName()
                    + " đã tự hủy vì quán chưa xác nhận trong " + HOLD.toMinutes() + " phút. Bạn có thể đặt lại.");
            owner(request, Notifier.BOOKING_CANCELLED, "Đơn " + describe(request) + " của " + customerOf(b)
                    + " đã tự hủy vì chưa được xác nhận trong " + HOLD.toMinutes() + " phút.");
        }
        return ids.size();
    }

    /** Confirmed bookings whose end has passed become COMPLETED; customers get a thank-you in the app. */
    public int completeFinished(OffsetDateTime now) {
        List<Long> ids = jdbc.sql("""
                UPDATE bookings SET status = 'COMPLETED' WHERE status = 'CONFIRMED' AND upper(period) <= ?
                RETURNING id
                """).param(now).query(Long.class).list();
        List<BookingRow> online = ids.stream().sorted().map(id -> repo.find(id).orElseThrow())
                .filter(b -> b.userId() != null).toList();
        for (List<BookingRow> request : byRequest(online)) {
            BookingRow b = request.getFirst();
            notifier.notifyInApp(b.userId(), Notifier.BOOKING_COMPLETED, "Cảm ơn bạn đã hát ở " + b.venueName()
                    + ". Đơn " + describe(request) + " đã hoàn thành.", b.id(), CUSTOMER_LINK);
        }
        return ids.size();
    }

    /** One reminder to the owner for each request pending for {@link #REMIND_AFTER}. */
    public int remindOwners(OffsetDateTime now) {
        List<Long> ids = jdbc.sql("""
                SELECT b.id FROM bookings b
                WHERE b.status = 'PENDING' AND b.expires_at > :now AND b.created_at <= :due
                  AND NOT EXISTS (SELECT 1 FROM notifications n JOIN bookings s ON s.id = n.booking_id
                                  WHERE n.type = 'BOOKING_REMINDER'
                                    AND (s.id = b.id OR s.request_id = b.request_id))
                ORDER BY b.id
                """)
                .param("now", now).param("due", now.minus(REMIND_AFTER))
                .query(Long.class).list();
        int sent = 0;
        List<BookingRow> due = ids.stream().map(id -> repo.find(id).orElseThrow()).toList();
        for (List<BookingRow> request : byRequest(due)) {
            BookingRow b = request.getFirst();
            long left = Math.max(1, Duration.between(now, b.expiresAt()).toMinutes());
            if (owner(request, Notifier.BOOKING_REMINDER, "Nhắc: đơn " + describe(request) + " của "
                    + customerOf(b) + " đang chờ bạn xác nhận, còn khoảng " + left + " phút trước khi tự hủy.")) {
                sent++;
            }
        }
        return sent;
    }

    // ---------------------------------------------------------------- notices

    /** A new request, one booking per room. */
    public void created(List<BookingRow> request) {
        BookingRow b = request.getFirst();
        if (b.userId() != null && b.expiresAt() != null) {
            notifier.notifyInApp(b.userId(), Notifier.BOOKING_PENDING, b.venueName() + " giữ chỗ cho bạn đến "
                    + local(b.expiresAt()).format(HHMM) + " trong lúc chờ xác nhận: " + describe(request) + ".",
                    b.id(), CUSTOMER_LINK);
        }
        owner(request, Notifier.NEW_BOOKING, "Đơn mới: " + describe(request) + ", " + money(total(request))
                + ". Khách: " + customerOf(b) + (b.contactPhone() != null ? " – " + b.contactPhone() : "")
                + ". Vui lòng xác nhận trong " + HOLD.toMinutes() + " phút, quá hạn đơn tự hủy.");
    }

    /** Bookings confirmed together: one booking, or every room of a request. */
    public void confirmed(List<BookingRow> bookings) {
        customer(bookings, Notifier.BOOKING_CONFIRMED, bookings.getFirst().venueName() + " đã xác nhận đơn "
                + describe(bookings) + ", " + money(total(bookings)) + ". Hẹn gặp bạn!");
    }

    public void rejected(List<BookingRow> bookings) {
        customer(bookings, Notifier.BOOKING_CANCELLED, bookings.getFirst().venueName() + " đã từ chối đơn "
                + describe(bookings) + ". Bạn có thể chọn khung giờ khác.");
    }

    public void cancelledByOwner(BookingRow b) {
        customer(List.of(b), Notifier.BOOKING_CANCELLED, b.venueName() + " đã hủy đơn " + describe(b)
                + ". Liên hệ quán nếu bạn cần thêm thông tin.");
    }

    public void cancelledByCustomer(BookingRow b) {
        owner(List.of(b), Notifier.BOOKING_CANCELLED, customerOf(b) + " đã hủy đơn " + describe(b) + ".");
    }

    public void extended(BookingRow b) {
        customer(List.of(b), Notifier.OTHER, b.venueName() + " đã gia hạn đơn của bạn: " + describe(b) + ", tổng mới "
                + money(b.priceTotal()) + ".");
    }

    // ---------------------------------------------------------------- text

    /** "Phòng 2 (Couple box), 19:00–21:00 ngày 12/12". */
    public String describe(BookingRow b) {
        return describe(List.of(b));
    }

    /** "Phòng 1 (Couple box) 19:00–21:00, Phòng 3 (Family box) 20:00–22:00 ngày 12/12" for several rooms. */
    public String describe(List<BookingRow> bookings) {
        String day = " ngày " + local(bookings.getFirst().start()).format(DAY);
        if (bookings.size() == 1) {
            BookingRow b = bookings.getFirst();
            return b.roomName() + " (" + b.roomType() + "), " + span(b) + day;
        }
        return bookings.stream().map(b -> b.roomName() + " (" + b.roomType() + ") " + span(b))
                .collect(Collectors.joining(", ")) + day;
    }

    private String span(BookingRow b) {
        return local(b.start()).format(HHMM) + "–" + local(b.end()).format(HHMM);
    }

    /** Null when any booking has no price (walk-ins without a price list). */
    private static Integer total(List<BookingRow> bookings) {
        int sum = 0;
        for (BookingRow b : bookings) {
            if (b.priceTotal() == null) {
                return null;
            }
            sum += b.priceTotal();
        }
        return sum;
    }

    /** Bookings grouped by request, in their first booking's order. */
    private static Collection<List<BookingRow>> byRequest(List<BookingRow> bookings) {
        Map<String, List<BookingRow>> groups = new LinkedHashMap<>();
        for (BookingRow b : bookings) {
            groups.computeIfAbsent(b.requestKey(), k -> new ArrayList<>()).add(b);
        }
        return groups.values();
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

    /** One notice for the bookings, linked to the first. */
    private void customer(List<BookingRow> bookings, String type, String text) {
        BookingRow b = bookings.getFirst();
        if (b.userId() != null) {
            notifier.notify(b.userId(), type, text, b.id(), null, CUSTOMER_LINK);
        }
    }

    private boolean owner(List<BookingRow> bookings, String type, String text) {
        BookingRow b = bookings.getFirst();
        if (b.ownerId() == null) {
            return false;
        }
        notifier.notify(b.ownerId(), type, text, b.id(), null, ownerLink(b));
        return true;
    }
}
