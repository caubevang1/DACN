package vn.musicbox.pricing.repository;

import java.sql.Array;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.pricing.dto.PriceDraft.RoomTypeDraft;
import vn.musicbox.pricing.dto.PriceDraft.RuleDraft;
import vn.musicbox.pricing.service.PriceRuleChecker;
import vn.musicbox.pricing.service.PriceRuleChecker.KnownRoomType;

/** Room types and the active price list as a draft (used by the worker and the review page). */
@Repository
public class PriceReadRepository {

    private final JdbcClient jdbc;

    public PriceReadRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code origin}: AI, OWNER, OWNER_CONFIRMED, ADMIN. */
    public record ActivePrice(long id, String origin, LocalDate confirmedAt, PriceDraft draft) {
    }

    /** Existing room types keyed by normalized name. */
    public Map<String, KnownRoomType> roomTypes(long venueId) {
        Map<String, KnownRoomType> out = new LinkedHashMap<>();
        jdbc.sql("SELECT name, min_capacity, max_capacity FROM room_types WHERE venue_id = ? ORDER BY max_capacity, name")
                .param(venueId)
                .query((rs, i) -> new KnownRoomType(rs.getString("name"), rs.getInt("min_capacity"),
                        rs.getInt("max_capacity")))
                .list()
                .forEach(t -> out.put(PriceRuleChecker.key(t.name()), t));
        return out;
    }

    /** Active price list, shaped like proposal content for diffing. */
    public Optional<ActivePrice> activePrice(long venueId) {
        record Head(long id, String origin, LocalDate effectiveFrom, LocalDate confirmedAt) {
        }
        Optional<Head> head = jdbc.sql("""
                SELECT id, origin, effective_from, confirmed_at FROM price_lists
                WHERE venue_id = ? AND status = 'ACTIVE'
                """)
                .param(venueId)
                .query((rs, i) -> new Head(rs.getLong("id"), rs.getString("origin"),
                        rs.getObject("effective_from", LocalDate.class), rs.getObject("confirmed_at", LocalDate.class)))
                .optional();
        if (head.isEmpty()) {
            return Optional.empty();
        }
        long id = head.get().id();
        Map<String, RoomTypeDraft> types = new LinkedHashMap<>();
        List<RuleDraft> rules = jdbc.sql("""
                SELECT rt.name, rt.min_capacity, rt.max_capacity, r.day_group, r.start_time, r.end_time,
                       r.price_per_hour, r.unit_guessed
                FROM price_rules r JOIN room_types rt ON rt.id = r.room_type_id
                WHERE r.price_list_id = ?
                ORDER BY rt.max_capacity, rt.name, r.day_group[1], r.start_time
                """)
                .param(id)
                .query((rs, i) -> {
                    String name = rs.getString("name");
                    types.putIfAbsent(name, new RoomTypeDraft(name, rs.getInt("min_capacity"), rs.getInt("max_capacity")));
                    return new RuleDraft(name, days(rs.getArray("day_group")),
                            hhmm(rs.getObject("start_time", LocalTime.class)),
                            hhmm(rs.getObject("end_time", LocalTime.class)),
                            rs.getInt("price_per_hour"), rs.getBoolean("unit_guessed"));
                })
                .list();
        return Optional.of(new ActivePrice(id, head.get().origin(), head.get().confirmedAt(),
                new PriceDraft(head.get().effectiveFrom(), List.copyOf(types.values()), rules, null, null)));
    }

    private static List<Integer> days(Array array) throws SQLException {
        List<Integer> out = new ArrayList<>();
        for (Object o : (Object[]) array.getArray()) {
            out.add(((Number) o).intValue());
        }
        return out;
    }

    private static String hhmm(LocalTime t) {
        return String.format("%02d:%02d", t.getHour(), t.getMinute());
    }
}
