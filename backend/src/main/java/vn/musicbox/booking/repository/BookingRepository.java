package vn.musicbox.booking.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.musicbox.booking.service.BookingGrid.Hours;
import vn.musicbox.booking.service.BookingGrid.Room;
import vn.musicbox.booking.service.BookingPricer.Rule;

/** Bookings, rooms, opening hours and active price rules (used by the API server and the worker). */
@Repository
public class BookingRepository {

    /** Booking statuses that hold a room; a PENDING one only until {@code expires_at}. */
    public static final String HOLDING = """
            (b.status IN ('CONFIRMED', 'COMPLETED') OR (b.status = 'PENDING' AND b.expires_at > :now))""";

    private static final String SELECT = """
            SELECT b.id, b.room_id, r.name AS room_name, t.name AS room_type, v.id AS venue_id, v.name AS venue_name,
                   v.slug AS venue_slug, v.owner_id, b.user_id, u.display_name AS customer_name, b.kind,
                   lower(b.period) AS start_at, upper(b.period) AS end_at, b.status, b.cancel_reason, b.expires_at,
                   b.price_total, b.price_detail::text AS price_detail, b.price_list_id, b.contact_phone, b.created_at
            FROM bookings b
            JOIN rooms r ON r.id = b.room_id
            JOIN room_types t ON t.id = r.room_type_id
            JOIN venues v ON v.id = r.venue_id
            LEFT JOIN users u ON u.id = b.user_id
            """;

    private final JdbcClient jdbc;

    public BookingRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record VenueHead(long id, String name, String slug, String status, Long ownerId, int minBookingMinutes) {
    }

    public record BookingRow(long id, long roomId, String roomName, String roomType, long venueId, String venueName,
            String venueSlug, Long ownerId, Long userId, String customerName, String kind, OffsetDateTime start,
            OffsetDateTime end, String status, String cancelReason, OffsetDateTime expiresAt, Integer priceTotal,
            String priceDetail, Long priceListId, String contactPhone, OffsetDateTime createdAt) {
    }

    public record ActiveRules(long priceListId, Map<Long, List<Rule>> byRoomType) {
    }

    public record NewBooking(long roomId, Long userId, String kind, OffsetDateTime start, OffsetDateTime end,
            String status, OffsetDateTime expiresAt, Integer priceTotal, String priceDetail, Long priceListId,
            String contactPhone, OffsetDateTime createdAt) {
    }

    // ---------------------------------------------------------------- venue data

    public Optional<VenueHead> venueBySlug(String slug) {
        return venue("slug = ?", slug);
    }

    public Optional<VenueHead> venueById(long id) {
        return venue("id = ?", id);
    }

    public Optional<VenueHead> venueOfRoom(long roomId) {
        return venue("id = (SELECT venue_id FROM rooms WHERE id = ?)", roomId);
    }

    private Optional<VenueHead> venue(String where, Object param) {
        return jdbc.sql("SELECT id, name, slug, status, owner_id, min_booking_minutes FROM venues WHERE " + where)
                .param(param)
                .query((rs, i) -> new VenueHead(rs.getLong("id"), rs.getString("name"), rs.getString("slug"),
                        rs.getString("status"), rs.getObject("owner_id", Long.class), rs.getInt("min_booking_minutes")))
                .optional();
    }

    public List<Hours> hours(long venueId) {
        return jdbc.sql("SELECT weekday, open_time, close_time FROM opening_hours WHERE venue_id = ?")
                .param(venueId)
                .query((rs, i) -> new Hours(rs.getInt("weekday"), rs.getObject("open_time", LocalTime.class),
                        rs.getObject("close_time", LocalTime.class)))
                .list();
    }

    /** Active rooms, smallest room type first. */
    public List<Room> rooms(long venueId) {
        return jdbc.sql("""
                SELECT r.id, r.name, r.room_type_id, t.name AS type_name, t.min_capacity, t.max_capacity
                FROM rooms r JOIN room_types t ON t.id = r.room_type_id
                WHERE r.venue_id = ? AND r.active
                ORDER BY t.max_capacity, t.name, length(r.name), r.name
                """)
                .param(venueId)
                .query((rs, i) -> new Room(rs.getLong("id"), rs.getString("name"), rs.getLong("room_type_id"),
                        rs.getString("type_name"), rs.getInt("min_capacity"), rs.getInt("max_capacity")))
                .list();
    }

    public Optional<Room> room(long venueId, long roomId) {
        return rooms(venueId).stream().filter(r -> r.id() == roomId).findFirst();
    }

    public Optional<ActiveRules> activeRules(long venueId) {
        Optional<Long> list = jdbc.sql("SELECT id FROM price_lists WHERE venue_id = ? AND status = 'ACTIVE'")
                .param(venueId).query(Long.class).optional();
        if (list.isEmpty()) {
            return Optional.empty();
        }
        Map<Long, List<Rule>> byType = new HashMap<>();
        jdbc.sql("""
                SELECT room_type_id, day_group, start_time, end_time, price_per_hour
                FROM price_rules WHERE price_list_id = ? ORDER BY id
                """)
                .param(list.get())
                .query((rs, i) -> {
                    Rule rule = new Rule(days(rs), rs.getObject("start_time", LocalTime.class),
                            rs.getObject("end_time", LocalTime.class), rs.getInt("price_per_hour"));
                    byType.computeIfAbsent(rs.getLong("room_type_id"), k -> new ArrayList<>()).add(rule);
                    return rule;
                })
                .list();
        return Optional.of(new ActiveRules(list.get(), byType));
    }

    private static Set<Integer> days(ResultSet rs) throws SQLException {
        Object[] raw = (Object[]) rs.getArray("day_group").getArray();
        Set<Integer> days = new LinkedHashSet<>();
        Arrays.stream(raw).forEach(d -> days.add(((Number) d).intValue()));
        return days;
    }

    /** Whether the venue is open over the whole local range (V2 {@code venue_open_during}). */
    public boolean openDuring(long venueId, LocalDateTime from, LocalDateTime to) {
        return jdbc.sql("SELECT venue_open_during(?, ?, ?)").params(venueId, from, to).query(Boolean.class).single();
    }

    // ---------------------------------------------------------------- bookings

    /** Bookings of a venue overlapping [from, to) that hold their room at {@code now}. */
    public List<BookingRow> holding(long venueId, OffsetDateTime from, OffsetDateTime to, OffsetDateTime now) {
        return jdbc.sql(SELECT + """
                WHERE r.venue_id = :venue AND b.period && tstzrange(:from, :to) AND """ + HOLDING + """

                ORDER BY lower(b.period), b.id
                """)
                .param("venue", venueId).param("from", from).param("to", to).param("now", now)
                .query(BookingRepository::row)
                .list();
    }

    public Optional<BookingRow> find(long id) {
        return jdbc.sql(SELECT + " WHERE b.id = ?").param(id).query(BookingRepository::row).optional();
    }

    /** Locks the booking row for a status change. */
    public Optional<BookingRow> lock(long id) {
        jdbc.sql("SELECT id FROM bookings WHERE id = ? FOR UPDATE").param(id).query(Long.class).optional();
        return find(id);
    }

    public List<BookingRow> ofUser(long userId, int limit) {
        return jdbc.sql(SELECT + " WHERE b.user_id = ? ORDER BY lower(b.period) DESC, b.id DESC LIMIT ?")
                .params(userId, limit).query(BookingRepository::row).list();
    }

    /** Serializes a user's booking requests (pending-limit check). */
    public void lockUser(long userId) {
        jdbc.sql("SELECT id FROM users WHERE id = ? FOR UPDATE").param(userId).query(Long.class).single();
    }

    public String userPhone(long userId) {
        return jdbc.sql("SELECT phone FROM users WHERE id = ?").param(userId).query(String.class).optional()
                .orElse(null);
    }

    public long pendingCount(long userId, OffsetDateTime now) {
        return jdbc.sql("""
                SELECT count(*) FROM bookings WHERE user_id = ? AND status = 'PENDING' AND expires_at > ?
                """).params(userId, now).query(Long.class).single();
    }

    public long insert(NewBooking b) {
        return jdbc.sql("""
                INSERT INTO bookings (room_id, user_id, kind, period, status, expires_at, price_total, price_detail,
                                      price_list_id, contact_phone, created_at)
                VALUES (:room, :user, :kind, tstzrange(:from, :to, '[)'), :status, :expires, :total,
                        CAST(:detail AS jsonb), :list, :phone, :created)
                RETURNING id
                """)
                .param("room", b.roomId()).param("user", b.userId()).param("kind", b.kind())
                .param("from", b.start()).param("to", b.end()).param("status", b.status())
                .param("expires", b.expiresAt()).param("total", b.priceTotal()).param("detail", b.priceDetail())
                .param("list", b.priceListId()).param("phone", b.contactPhone()).param("created", b.createdAt())
                .query(Long.class).single();
    }

    /** CANCELLED needs a reason; any other status clears it. */
    public void setStatus(long id, String status, String cancelReason) {
        jdbc.sql("UPDATE bookings SET status = ?, cancel_reason = ? WHERE id = ?")
                .params(status, cancelReason, id).update();
    }

    public void extend(long id, OffsetDateTime end, Integer priceTotal, String priceDetail, Long priceListId) {
        jdbc.sql("""
                UPDATE bookings SET period = tstzrange(lower(period), :end, '[)'), price_total = :total,
                                    price_detail = CAST(:detail AS jsonb), price_list_id = :list
                WHERE id = :id
                """)
                .param("end", end).param("total", priceTotal).param("detail", priceDetail)
                .param("list", priceListId).param("id", id).update();
    }

    private static BookingRow row(ResultSet rs, int i) throws SQLException {
        return new BookingRow(rs.getLong("id"), rs.getLong("room_id"), rs.getString("room_name"),
                rs.getString("room_type"), rs.getLong("venue_id"), rs.getString("venue_name"),
                rs.getString("venue_slug"), rs.getObject("owner_id", Long.class), rs.getObject("user_id", Long.class),
                rs.getString("customer_name"), rs.getString("kind"), rs.getObject("start_at", OffsetDateTime.class),
                rs.getObject("end_at", OffsetDateTime.class), rs.getString("status"), rs.getString("cancel_reason"),
                rs.getObject("expires_at", OffsetDateTime.class), rs.getObject("price_total", Integer.class),
                rs.getString("price_detail"), rs.getObject("price_list_id", Long.class),
                rs.getString("contact_phone"), rs.getObject("created_at", OffsetDateTime.class));
    }
}
