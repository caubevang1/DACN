package vn.musicbox.venue.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.musicbox.venue.dto.AdminVenueDtos.AdminVenueFilter;
import vn.musicbox.venue.dto.AdminVenueDtos.AdminVenuePage;
import vn.musicbox.venue.dto.AdminVenueDtos.AdminVenueRow;
import vn.musicbox.venue.dto.AdminVenueDtos.ChainOption;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueEditView;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueStats;
import vn.musicbox.venue.dto.VenueDtos.AvatarView;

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

    public AdminVenuePage list(AdminVenueFilter f, int page, int size) {
        Map<String, Object> params = new HashMap<>();
        StringBuilder where = new StringBuilder(" WHERE true");
        if (f.q() != null) {
            // name, address or chain
            where.append(" AND (search_text(v.name) LIKE '%' || search_text(:q) || '%' OR v.slug LIKE '%' || :q || '%'")
                    .append(" OR search_text(coalesce(v.address_norm, v.address_raw, '')) LIKE '%' || search_text(:q) || '%'")
                    .append(" OR search_text(coalesce(c.name, '')) LIKE '%' || search_text(:q) || '%')");
            params.put("q", f.q().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_"));
        }
        if (f.status() != null) {
            where.append(" AND v.status = :status");
            params.put("status", f.status());
        }
        if (f.ward() != null) {
            where.append(" AND v.ward = :ward");
            params.put("ward", f.ward());
        }
        if (f.missingLocation()) {
            where.append(" AND v.location IS NULL AND v.status <> 'MERGED'");
        }
        if (f.hasOwner()) {
            where.append(" AND v.owner_id IS NOT NULL");
        }
        String from = " FROM venues v LEFT JOIN chains c ON c.id = v.chain_id";
        long total = jdbc.sql("SELECT count(*)" + from + where).params(params).query(Long.class).single();
        params.put("limit", size);
        params.put("offset", (long) page * size);
        List<AdminVenueRow> items = jdbc.sql("""
                SELECT v.id, v.slug, v.name, coalesce(v.address_norm, v.address_raw) AS address, v.ward, v.status,
                       c.name AS chain_name, v.location IS NOT NULL AS has_location, u.email AS owner_email,
                       u.display_name AS owner_name, v.data_version, %s AS avatar_key
                FROM venues v
                LEFT JOIN chains c ON c.id = v.chain_id
                LEFT JOIN users u ON u.id = v.owner_id
                LEFT JOIN venue_pages vp ON vp.venue_id = v.id
                """.formatted(VenueAvatarRepository.SHOWN_KEY) + where + " ORDER BY v.name, v.id LIMIT :limit OFFSET :offset")
                .params(params)
                .query((rs, i) -> new AdminVenueRow(rs.getLong("id"), rs.getString("slug"), rs.getString("name"),
                        rs.getString("address"), rs.getString("ward"), rs.getString("status"),
                        rs.getString("chain_name"), rs.getBoolean("has_location"), rs.getString("owner_email"),
                        rs.getString("owner_name"), rs.getInt("data_version"),
                        AvatarView.urlOf(rs.getLong("id"), rs.getString("avatar_key"))))
                .list();
        VenueStats stats = jdbc.sql("""
                SELECT count(*) FILTER (WHERE status <> 'MERGED') AS all_venues,
                       count(*) FILTER (WHERE status = 'ACTIVE') AS active,
                       count(*) FILTER (WHERE location IS NULL AND status <> 'MERGED') AS missing_location,
                       count(*) FILTER (WHERE owner_id IS NOT NULL AND status <> 'MERGED') AS with_owner
                FROM venues
                """)
                .query((rs, i) -> new VenueStats(rs.getLong("all_venues"), rs.getLong("active"),
                        rs.getLong("missing_location"), rs.getLong("with_owner")))
                .single();
        return new AdminVenuePage(items, total, page, size, stats.missingLocation(), stats);
    }

    public Optional<VenueEditView> findForEdit(long id) {
        return jdbc.sql("""
                SELECT v.id, v.slug, v.name, coalesce(v.address_norm, v.address_raw) AS address, v.ward,
                       ST_Y(v.location::geometry) AS lat, ST_X(v.location::geometry) AS lng, v.phone, v.status,
                       c.slug AS chain_slug, vp.page_url, v.min_booking_minutes, v.data_version, u.email AS owner_email,
                       v.avatar_key AS uploaded_avatar, vp.avatar_key AS fanpage_avatar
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
                        rs.getInt("data_version"), rs.getString("owner_email"),
                        AvatarView.of(rs.getLong("id"), rs.getString("uploaded_avatar"), rs.getString("fanpage_avatar"))))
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

    /** Changes only the status; the old one (null = not found), MERGED venues are left alone. */
    public Optional<String> setStatus(long id, String status) {
        return jdbc.sql("""
                UPDATE venues v SET status = :status, data_version = v.data_version + 1
                FROM (SELECT id, status FROM venues WHERE id = :id FOR UPDATE) old
                WHERE v.id = old.id AND old.status <> 'MERGED' AND old.status <> :status
                RETURNING old.status
                """).param("id", id).param("status", status).query(String.class).optional();
    }

    /**
     * Result of {@link #setFanpage}: the page row now in place (null when removed), whether its URL is new,
     * and the avatar key of the old page that no longer applies (its file is to be deleted).
     */
    public record FanpageChange(Long pageId, boolean urlChanged, String droppedAvatarKey) {
    }

    /** Sets, changes or (with null) removes the fanpage; a new URL forgets the old page's picture. */
    public FanpageChange setFanpage(long venueId, String pageUrl) {
        record Current(long id, String url, String avatarKey) {
        }
        Optional<Current> current = jdbc.sql("""
                SELECT id, page_url, avatar_key FROM venue_pages WHERE venue_id = ? FOR UPDATE
                """)
                .param(venueId)
                .query((rs, i) -> new Current(rs.getLong("id"), rs.getString("page_url"), rs.getString("avatar_key")))
                .optional();
        if (pageUrl == null) {
            int deleted = jdbc.sql("DELETE FROM venue_pages WHERE venue_id = ? AND NOT connected").param(venueId).update();
            return new FanpageChange(null, false, deleted == 0 ? null : current.map(Current::avatarKey).orElse(null));
        }
        if (current.isPresent() && current.get().url().equals(pageUrl)) {
            return new FanpageChange(current.get().id(), false, null);
        }
        long id = jdbc.sql("""
                INSERT INTO venue_pages (venue_id, page_url) VALUES (?, ?)
                ON CONFLICT (venue_id) DO UPDATE
                    SET page_url = EXCLUDED.page_url, avatar_key = NULL, avatar_checked_at = NULL
                RETURNING id
                """)
                .params(venueId, pageUrl)
                .query(Long.class)
                .single();
        return new FanpageChange(id, true, current.map(Current::avatarKey).orElse(null));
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
