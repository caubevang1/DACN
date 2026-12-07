package vn.musicbox.venue.repository;

import java.sql.Array;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.musicbox.venue.dto.VenueDtos.ChainRef;
import vn.musicbox.venue.dto.VenueDtos.EventView;
import vn.musicbox.venue.dto.VenueDtos.OpeningHour;
import vn.musicbox.venue.dto.VenueDtos.RoomTypeView;
import vn.musicbox.venue.dto.VenueDtos.SourceView;

/** Reads the parts of the venue detail page. */
@Repository
public class VenueDetailRepository {

    private final JdbcClient jdbc;

    public VenueDetailRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record VenueRow(long id, String slug, String name, String status, String address, String ward,
            Double lat, Double lng, String phone, int minBookingMinutes, ChainRef chain, String fanpageUrl,
            String mergedIntoSlug, boolean openNow, boolean hasOwner) {
    }

    public record PriceListRow(long id, String origin, LocalDate effectiveFrom, LocalDate confirmedAt,
            SourceView source) {
    }

    public record PriceRuleRow(long roomTypeId, List<Integer> days, LocalTime start, LocalTime end,
            int pricePerHour, boolean unitGuessed) {
    }

    public Optional<VenueRow> findBySlug(String slug, LocalDateTime now) {
        return jdbc.sql("""
                SELECT v.id, v.slug, v.name, v.status, coalesce(v.address_norm, v.address_raw) AS address, v.ward,
                       ST_Y(v.location::geometry) AS lat, ST_X(v.location::geometry) AS lng,
                       v.phone, v.min_booking_minutes, c.slug AS chain_slug, c.name AS chain_name,
                       vp.page_url, m.slug AS merged_slug, venue_open_at(v.id, :now) AS open_now,
                       v.owner_id IS NOT NULL AS has_owner
                FROM venues v
                LEFT JOIN chains c ON c.id = v.chain_id
                LEFT JOIN venue_pages vp ON vp.venue_id = v.id
                LEFT JOIN venues m ON m.id = v.merged_into_id
                WHERE v.slug = :slug
                """)
                .param("slug", slug)
                .param("now", now)
                .query((rs, i) -> {
                    String chainSlug = rs.getString("chain_slug");
                    return new VenueRow(rs.getLong("id"), rs.getString("slug"), rs.getString("name"),
                            rs.getString("status"), rs.getString("address"), rs.getString("ward"),
                            (Double) rs.getObject("lat"), (Double) rs.getObject("lng"), rs.getString("phone"),
                            rs.getInt("min_booking_minutes"),
                            chainSlug == null ? null : new ChainRef(chainSlug, rs.getString("chain_name")),
                            rs.getString("page_url"), rs.getString("merged_slug"), rs.getBoolean("open_now"),
                            rs.getBoolean("has_owner"));
                })
                .optional();
    }

    public List<OpeningHour> openingHours(long venueId) {
        return jdbc.sql("""
                SELECT weekday, open_time, close_time, overnight FROM opening_hours
                WHERE venue_id = ? ORDER BY weekday, open_time
                """)
                .param(venueId)
                .query((rs, i) -> new OpeningHour(rs.getInt("weekday"), rs.getObject("open_time", LocalTime.class),
                        rs.getObject("close_time", LocalTime.class), rs.getBoolean("overnight")))
                .list();
    }

    public List<RoomTypeView> roomTypes(long venueId) {
        return jdbc.sql("""
                SELECT id, name, min_capacity, max_capacity FROM room_types
                WHERE venue_id = ? ORDER BY max_capacity, name
                """)
                .param(venueId)
                .query((rs, i) -> new RoomTypeView(rs.getLong("id"), rs.getString("name"),
                        rs.getInt("min_capacity"), rs.getInt("max_capacity")))
                .list();
    }

    public Optional<PriceListRow> activePriceList(long venueId) {
        return jdbc.sql("""
                SELECT pl.id, pl.origin, pl.effective_from, pl.confirmed_at,
                       s.kind, s.channel, s.url, s.posted_at, s.collected_at
                FROM price_lists pl LEFT JOIN sources s ON s.id = pl.source_id
                WHERE pl.venue_id = ? AND pl.status = 'ACTIVE'
                """)
                .param(venueId)
                .query((rs, i) -> {
                    String kind = rs.getString("kind");
                    SourceView source = kind == null ? null
                            : new SourceView(kind, rs.getString("channel"), rs.getString("url"),
                                    rs.getObject("posted_at", OffsetDateTime.class),
                                    rs.getObject("collected_at", OffsetDateTime.class));
                    return new PriceListRow(rs.getLong("id"), rs.getString("origin"),
                            rs.getObject("effective_from", LocalDate.class),
                            rs.getObject("confirmed_at", LocalDate.class), source);
                })
                .optional();
    }

    public List<PriceRuleRow> priceRules(long priceListId) {
        return jdbc.sql("""
                SELECT room_type_id, day_group, start_time, end_time, price_per_hour, unit_guessed
                FROM price_rules WHERE price_list_id = ?
                ORDER BY room_type_id, day_group[1], start_time
                """)
                .param(priceListId)
                .query((rs, i) -> new PriceRuleRow(rs.getLong("room_type_id"), days(rs.getArray("day_group")),
                        rs.getObject("start_time", LocalTime.class), rs.getObject("end_time", LocalTime.class),
                        rs.getInt("price_per_hour"), rs.getBoolean("unit_guessed")))
                .list();
    }

    /** Events not yet ended (end_date >= today), including upcoming ones. */
    public List<EventView> events(long venueId, LocalDate today) {
        return jdbc.sql("""
                SELECT e.id, e.type, e.title, e.conditions, e.start_date, e.end_date, e.end_guessed, s.url, s.channel
                FROM events e LEFT JOIN sources s ON s.id = e.source_id
                WHERE e.venue_id = ? AND e.end_date >= ?
                ORDER BY e.start_date, e.id
                """)
                .params(venueId, today)
                .query((rs, i) -> new EventView(rs.getLong("id"), rs.getString("type"), rs.getString("title"),
                        rs.getString("conditions"), rs.getObject("start_date", LocalDate.class),
                        rs.getObject("end_date", LocalDate.class), rs.getBoolean("end_guessed"),
                        rs.getString("url"), rs.getString("channel")))
                .list();
    }

    public record ChainRow(long id, String slug, String name) {
    }

    public Optional<ChainRow> chainBySlug(String slug) {
        return jdbc.sql("SELECT id, slug, name FROM chains WHERE slug = ?")
                .param(slug)
                .query((rs, i) -> new ChainRow(rs.getLong("id"), rs.getString("slug"), rs.getString("name")))
                .optional();
    }

    private static List<Integer> days(Array array) throws SQLException {
        List<Integer> out = new ArrayList<>();
        for (Object o : (Object[]) array.getArray()) {
            out.add(((Number) o).intValue());
        }
        return out;
    }
}
