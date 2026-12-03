package vn.musicbox.venue.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.musicbox.venue.dto.AdminVenueDtos.AdminVenuePage;
import vn.musicbox.venue.dto.AdminVenueDtos.AdminVenueRow;
import vn.musicbox.venue.dto.AdminVenueDtos.ChainOption;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueEditView;

/** Venue reads/writes for the admin pages (any status). */
@Repository
public class VenueWriteRepository {

    private static final String POINT = "ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography";

    private final JdbcClient jdbc;

    public VenueWriteRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Normalized values to write; lat/lng are both null or both set. */
    public record VenueValues(String name, String address, String ward, Double lat, Double lng, String phone,
            String status, Long chainId, int minBookingMinutes) {

        boolean hasPoint() {
            return lat != null && lng != null;
        }
    }

    public AdminVenuePage list(String q, String status, int page, int size) {
        Map<String, Object> params = new HashMap<>();
        StringBuilder where = new StringBuilder(" WHERE true");
        if (q != null) {
            where.append(" AND (search_text(v.name) LIKE '%' || search_text(:q) || '%' OR v.slug LIKE '%' || :q || '%')");
            params.put("q", q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_"));
        }
        if (status != null) {
            where.append(" AND v.status = :status");
            params.put("status", status);
        }
        long total = jdbc.sql("SELECT count(*) FROM venues v" + where).params(params).query(Long.class).single();
        params.put("limit", size);
        params.put("offset", (long) page * size);
        List<AdminVenueRow> items = jdbc.sql("""
                SELECT v.id, v.slug, v.name, v.ward, v.status, c.name AS chain_name,
                       v.location IS NOT NULL AS has_location, u.email AS owner_email, v.data_version
                FROM venues v
                LEFT JOIN chains c ON c.id = v.chain_id
                LEFT JOIN users u ON u.id = v.owner_id
                """ + where + " ORDER BY v.name, v.id LIMIT :limit OFFSET :offset")
                .params(params)
                .query((rs, i) -> new AdminVenueRow(rs.getLong("id"), rs.getString("slug"), rs.getString("name"),
                        rs.getString("ward"), rs.getString("status"), rs.getString("chain_name"),
                        rs.getBoolean("has_location"), rs.getString("owner_email"), rs.getInt("data_version")))
                .list();
        return new AdminVenuePage(items, total, page, size);
    }

    public Optional<VenueEditView> findForEdit(long id) {
        return jdbc.sql("""
                SELECT v.id, v.slug, v.name, coalesce(v.address_norm, v.address_raw) AS address, v.ward,
                       ST_Y(v.location::geometry) AS lat, ST_X(v.location::geometry) AS lng, v.phone, v.status,
                       c.slug AS chain_slug, vp.page_url, v.min_booking_minutes, v.data_version, u.email AS owner_email
                FROM venues v
                LEFT JOIN chains c ON c.id = v.chain_id
                LEFT JOIN venue_pages vp ON vp.venue_id = v.id
                LEFT JOIN users u ON u.id = v.owner_id
                WHERE v.id = ?
                """)
                .param(id)
                .query((rs, i) -> new VenueEditView(rs.getLong("id"), rs.getString("slug"), rs.getString("name"),
                        rs.getString("address"), rs.getString("ward"), (Double) rs.getObject("lat"),
                        (Double) rs.getObject("lng"), rs.getString("phone"), rs.getString("status"),
                        rs.getString("chain_slug"), rs.getString("page_url"), rs.getInt("min_booking_minutes"),
                        rs.getInt("data_version"), rs.getString("owner_email")))
                .optional();
    }

    public long insert(String slug, VenueValues v) {
        Map<String, Object> params = values(v);
        params.put("slug", slug);
        return jdbc.sql("""
                INSERT INTO venues (chain_id, name, slug, address_raw, ward, location, phone, status, min_booking_minutes)
                VALUES (:chainId, :name, :slug, :address, :ward, %s, :phone, :status, :minBooking)
                RETURNING id
                """.formatted(v.hasPoint() ? POINT : "NULL"))
                .params(params)
                .query(Long.class)
                .single();
    }

    /**
     * Updates only if {@code data_version} still matches; false when someone else saved first.
     * The admin's address is authoritative: written to address_raw, and the old normalized address is dropped when it changes.
     */
    public boolean update(long id, int expectedVersion, VenueValues v) {
        Map<String, Object> params = values(v);
        params.put("id", id);
        params.put("version", expectedVersion);
        return jdbc.sql("""
                UPDATE venues SET
                    chain_id = :chainId, name = :name, ward = :ward, location = %s, phone = :phone,
                    status = :status, min_booking_minutes = :minBooking,
                    address_norm = CASE WHEN address_raw IS DISTINCT FROM :address THEN NULL ELSE address_norm END,
                    address_raw = :address,
                    data_version = data_version + 1
                WHERE id = :id AND data_version = :version AND status <> 'MERGED'
                """.formatted(v.hasPoint() ? POINT : "NULL"))
                .params(params)
                .update() == 1;
    }

    public void setFanpage(long venueId, String pageUrl) {
        if (pageUrl == null) {
            jdbc.sql("DELETE FROM venue_pages WHERE venue_id = ? AND NOT connected").param(venueId).update();
            return;
        }
        jdbc.sql("""
                INSERT INTO venue_pages (venue_id, page_url) VALUES (?, ?)
                ON CONFLICT (venue_id) DO UPDATE SET page_url = EXCLUDED.page_url
                """)
                .params(venueId, pageUrl)
                .update();
    }

    public boolean slugExists(String slug) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM venues WHERE slug = ?)").param(slug).query(Boolean.class).single();
    }

    /** Duplicate: same name and address, ignoring accents and case. */
    public Optional<String> findDuplicate(String name, String address) {
        return jdbc.sql("""
                SELECT slug FROM venues
                WHERE search_text(name) = search_text(?)
                  AND search_text(coalesce(address_raw, '')) = search_text(?)
                LIMIT 1
                """)
                .params(name, address == null ? "" : address)
                .query(String.class)
                .optional();
    }

    public List<ChainOption> chains() {
        return jdbc.sql("SELECT slug, name FROM chains ORDER BY name")
                .query((rs, i) -> new ChainOption(rs.getString("slug"), rs.getString("name")))
                .list();
    }

    public Optional<Long> chainIdBySlug(String slug) {
        return jdbc.sql("SELECT id FROM chains WHERE slug = ?").param(slug).query(Long.class).optional();
    }

    public Optional<ChainRow> chainByNormalizedName(String normalizedName) {
        return jdbc.sql("SELECT id, slug, name FROM chains WHERE normalized_name = ?")
                .param(normalizedName)
                .query((rs, i) -> new ChainRow(rs.getLong("id"), rs.getString("slug"), rs.getString("name")))
                .optional();
    }

    public boolean chainSlugExists(String slug) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM chains WHERE slug = ?)").param(slug).query(Boolean.class).single();
    }

    public long insertChain(String name, String normalizedName, String slug) {
        return jdbc.sql("INSERT INTO chains (name, normalized_name, slug) VALUES (?, ?, ?) RETURNING id")
                .params(name, normalizedName, slug)
                .query(Long.class)
                .single();
    }

    public record ChainRow(long id, String slug, String name) {
    }

    private static Map<String, Object> values(VenueValues v) {
        Map<String, Object> params = new HashMap<>();
        params.put("chainId", v.chainId());
        params.put("name", v.name());
        params.put("address", v.address());
        params.put("ward", v.ward());
        params.put("phone", v.phone());
        params.put("status", v.status());
        params.put("minBooking", v.minBookingMinutes());
        if (v.hasPoint()) {
            params.put("lat", v.lat());
            params.put("lng", v.lng());
        }
        return params;
    }
}
