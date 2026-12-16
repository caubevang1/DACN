package vn.musicbox.venue.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.musicbox.venue.dto.VenueDtos.AvatarView;
import vn.musicbox.venue.dto.VenueDtos.ChainRef;
import vn.musicbox.venue.dto.VenueDtos.VenuePage;
import vn.musicbox.venue.dto.VenueDtos.VenueSummary;
import vn.musicbox.venue.dto.VenueDtos.WardCount;

/**
 * Searches active venues by name, location, ward, group size, price range and time window.
 * SQL is assembled from fixed fragments in this class; user input always goes through named parameters.
 */
@Repository
public class VenueSearchRepository {

    private static final String POINT = "ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography";

    private final JdbcClient jdbc;

    public VenueSearchRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Normalized search criteria; null fields are not filtered. */
    public record Criteria(
            String q,
            Double lat,
            Double lng,
            Double radiusKm,
            Bounds bounds,
            /** any of these; empty = everywhere */
            List<String> wards,
            Long chainId,
            /** only venues this user saved */
            Long savedBy,
            Integer people,
            Integer minPrice,
            Integer maxPrice,
            LocalDateTime windowFrom,
            LocalDateTime windowTo,
            boolean availableOnly,
            boolean openNow,
            boolean promotion,
            boolean overnight,
            String sort,
            int page,
            int size) {

        boolean hasPoint() {
            return lat != null && lng != null;
        }

        boolean hasWindow() {
            return windowFrom != null && windowTo != null;
        }
    }

    /** Map viewport in WGS84 degrees. */
    public record Bounds(double south, double west, double north, double east) {
    }

    public VenuePage search(Criteria c, LocalDateTime now) {
        Map<String, Object> params = new HashMap<>();
        params.put("now", now);
        params.put("today", now.toLocalDate());
        params.put("priceDay", c.hasWindow() ? c.windowFrom().toLocalDate() : now.toLocalDate());
        String available = "";
        if (c.availableOnly()) {
            long minutes = java.time.Duration.between(c.windowFrom(), c.windowTo()).toMinutes();
            if (c.windowFrom().isBefore(now) || c.windowFrom().isAfter(now.plusDays(30))
                    || c.windowFrom().getMinute() % 30 != 0 || minutes % 30 != 0 || minutes > 720) {
                return new VenuePage(List.of(), 0, c.page(), c.size());
            }
            params.put("duration", minutes);
            params.put("people", c.people());
            params.put("minPrice", c.minPrice());
            params.put("maxPrice", c.maxPrice());
            available = """
                     JOIN LATERAL available_room_prices(v.id, :wFrom, :wTo, :now,
                         CAST(:people AS integer), CAST(:minPrice AS integer), CAST(:maxPrice AS integer)) p ON true
                    """;
        }

        // per price rule: group size, time window
        StringBuilder ruleCond = new StringBuilder();
        if (c.people() != null) {
            ruleCond.append(" AND rt.max_capacity >= :people");
            params.put("people", c.people());
        }
        if (c.hasWindow()) {
            ruleCond.append(" AND price_rule_overlaps(r.day_group, r.start_time, r.end_time, :wFrom, :wTo)");
            params.put("wFrom", c.windowFrom());
            params.put("wTo", c.windowTo());
        }

        StringBuilder where = new StringBuilder(" WHERE v.status = 'ACTIVE'");
        if (c.q() != null) {
            where.append(" ").append("""
                     AND (search_text(v.name) LIKE '%' || search_text(:qLike) || '%'
                          OR search_text(:q) <% search_text(v.name)
                          OR search_text(coalesce(v.address_norm, v.address_raw, '')) LIKE '%' || search_text(:qLike) || '%')""");
            params.put("q", c.q());
            params.put("qLike", escapeLike(c.q()));
        }
        if (c.hasPoint()) {
            where.append(" AND ST_DWithin(v.location, ").append(POINT).append(", :radiusM)");
            params.put("lat", c.lat());
            params.put("lng", c.lng());
            params.put("radiusM", c.radiusKm() * 1000);
        }
        if (c.bounds() != null) {
            where.append(" AND v.location::geometry && ST_MakeEnvelope(:west, :south, :east, :north, 4326)");
            params.put("south", c.bounds().south());
            params.put("west", c.bounds().west());
            params.put("north", c.bounds().north());
            params.put("east", c.bounds().east());
        }
        if (!c.wards().isEmpty()) {
            where.append(" AND v.ward IN (:wards)");
            params.put("wards", c.wards());
        }
        if (c.chainId() != null) {
            where.append(" AND v.chain_id = :chainId");
            params.put("chainId", c.chainId());
        }
        if (c.savedBy() != null) {
            where.append(" AND v.id IN (SELECT s.venue_id FROM saved_venues s WHERE s.user_id = :savedBy)");
            params.put("savedBy", c.savedBy());
        }
        if (c.openNow()) {
            where.append(" AND venue_open_at(v.id, :now)");
        }
        if (c.promotion()) {
            where.append(" AND EXISTS (SELECT 1 FROM events e WHERE e.venue_id = v.id AND e.type = 'PROMOTION'"
                    + " AND e.start_date <= :today AND e.end_date >= :today)");
        }
        if (c.overnight()) {
            // past midnight, or open around the clock; a midnight close is not "overnight"
            where.append(" AND EXISTS (SELECT 1 FROM opening_hours ho WHERE ho.venue_id = v.id AND ho.overnight"
                    + " AND (ho.close_time > time '00:00' OR ho.open_time = ho.close_time))");
        }
        if (c.hasWindow()) {
            where.append(" AND venue_open_during(v.id, :wFrom, :wTo)");
        }
        if (c.availableOnly()) {
            where.append(" AND v.owner_id IS NOT NULL AND v.accepts_online_booking AND v.min_booking_minutes <= :duration");
        } else if (c.minPrice() != null || c.maxPrice() != null) {
            where.append(" ").append("""
                     AND EXISTS (SELECT 1 FROM price_lists pl
                                 JOIN price_rules r ON r.price_list_id = pl.id
                                 JOIN room_types rt ON rt.id = r.room_type_id
                                 WHERE pl.id = price_list_on(v.id, :priceDay)""").append(ruleCond);
            if (c.minPrice() != null) {
                where.append(" AND r.price_per_hour >= :minPrice");
                params.put("minPrice", c.minPrice());
            }
            if (c.maxPrice() != null) {
                where.append(" AND r.price_per_hour <= :maxPrice");
                params.put("maxPrice", c.maxPrice());
            }
            where.append(')');
        } else if (c.people() != null) {
            where.append(" AND EXISTS (SELECT 1 FROM room_types rt WHERE rt.venue_id = v.id AND rt.max_capacity >= :people)");
        }

        long total = jdbc.sql("SELECT count(*) FROM venues v " + available + where).params(params).query(Long.class).single();

        String sql = """
                SELECT v.id, v.slug, v.name, coalesce(v.address_norm, v.address_raw) AS address, v.ward,
                       ST_Y(v.location::geometry) AS lat, ST_X(v.location::geometry) AS lng,
                       %s AS distance_m,
                       %s AS relevance,
                       c.slug AS chain_slug, c.name AS chain_name,
                       p.price_from, p.price_to, apl.confirmed_at AS price_confirmed_at,
                       venue_open_at(v.id, :now) AS open_now,
                       EXISTS (SELECT 1 FROM events e
                               WHERE e.venue_id = v.id AND e.start_date <= :today AND e.end_date >= :today) AS has_event,
                       EXISTS (SELECT 1 FROM events e
                               WHERE e.venue_id = v.id AND e.type = 'PROMOTION'
                                 AND e.start_date <= :today AND e.end_date >= :today) AS has_promotion,
                       v.owner_id IS NOT NULL AS has_owner,
                       %s AS avatar_key,
                       venue_closes_at(v.id, :now) AS closes_at,
                       CASE WHEN venue_open_at(v.id, :now) THEN NULL ELSE venue_next_open(v.id, :now) END AS opens_at
                FROM venues v
                LEFT JOIN chains c ON c.id = v.chain_id
                LEFT JOIN venue_pages vp ON vp.venue_id = v.id
                LEFT JOIN price_lists apl ON apl.id = price_list_on(v.id, :priceDay)
                %s
                %s
                ORDER BY %s
                LIMIT :limit OFFSET :offset
                """.formatted(
                c.hasPoint() ? "round(ST_Distance(v.location, " + POINT + "))::int" : "NULL::int",
                c.q() != null ? "word_similarity(search_text(:q), search_text(v.name))" : "NULL::real",
                VenueAvatarRepository.SHOWN_KEY,
                c.availableOnly() ? available : """
                        LEFT JOIN LATERAL (
                            SELECT min(r.price_per_hour) AS price_from, max(r.price_per_hour) AS price_to
                            FROM price_rules r JOIN room_types rt ON rt.id = r.room_type_id
                            WHERE r.price_list_id = apl.id%s
                        ) p ON true
                        """.formatted(ruleCond),
                where,
                orderBy(c));
        params.put("limit", c.size());
        params.put("offset", (long) c.page() * c.size());

        List<VenueSummary> items = jdbc.sql(sql).params(params).query(VenueSearchRepository::summary).list();
        return new VenuePage(items, total, c.page(), c.size());
    }

    public List<WardCount> wards() {
        return jdbc.sql("""
                SELECT ward, count(*) AS venues FROM venues
                WHERE status = 'ACTIVE' AND ward IS NOT NULL
                GROUP BY ward ORDER BY ward
                """)
                .query((rs, i) -> new WardCount(rs.getString("ward"), rs.getLong("venues")))
                .list();
    }

    private static String orderBy(Criteria c) {
        String sort = c.sort();
        if (sort == null) {
            sort = c.q() != null ? "relevance" : c.hasPoint() ? "distance" : "name";
        }
        return switch (sort) {
            case "relevance" -> c.q() != null ? "relevance DESC, v.name, v.id" : "v.name, v.id";
            case "distance" -> c.hasPoint() ? "distance_m, v.id" : "v.name, v.id";
            case "price" -> "p.price_from ASC NULLS LAST, v.name, v.id";
            default -> "v.name, v.id";
        };
    }

    private static VenueSummary summary(ResultSet rs, int row) throws SQLException {
        String chainSlug = rs.getString("chain_slug");
        return new VenueSummary(
                rs.getLong("id"),
                rs.getString("slug"),
                rs.getString("name"),
                rs.getString("address"),
                rs.getString("ward"),
                (Double) rs.getObject("lat"),
                (Double) rs.getObject("lng"),
                (Integer) rs.getObject("distance_m"),
                chainSlug == null ? null : new ChainRef(chainSlug, rs.getString("chain_name")),
                (Integer) rs.getObject("price_from"),
                (Integer) rs.getObject("price_to"),
                rs.getObject("price_confirmed_at", LocalDate.class),
                rs.getBoolean("open_now"),
                rs.getBoolean("has_event"),
                rs.getBoolean("has_promotion"),
                rs.getBoolean("has_owner"),
                AvatarView.urlOf(rs.getLong("id"), rs.getString("avatar_key")),
                rs.getObject("closes_at", LocalTime.class), rs.getObject("opens_at", LocalDateTime.class));
    }

    /** LIKE wildcards in the keyword are matched literally. */
    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
