package vn.musicbox.owner.repository;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.musicbox.owner.dto.OwnerDtos.AwaitingRow;
import vn.musicbox.owner.dto.OwnerDtos.OwnedVenue;
import vn.musicbox.owner.dto.OwnerDtos.RoomTypeView;
import vn.musicbox.owner.dto.OwnerDtos.RoomView;
import vn.musicbox.venue.dto.VenueDtos.AvatarView;
import vn.musicbox.venue.repository.VenueAvatarRepository;

/** Opening hours, room types and rooms edited from the owner portal. */
@Repository
public class OwnerVenueRepository {

    private final JdbcClient jdbc;

    public OwnerVenueRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Venues of one owner with today's booking counts; {@code dayStart}/{@code dayEnd}: today in local time. */
    public List<OwnedVenue> venuesOf(long userId, OffsetDateTime dayStart, OffsetDateTime dayEnd, OffsetDateTime now) {
        return jdbc.sql("""
                SELECT v.id, v.name, v.slug, v.status, coalesce(v.address_norm, v.address_raw) AS address,
                       (SELECT count(*) FROM proposals p
                        WHERE p.venue_id = v.id AND p.status = 'AWAITING_OWNER') AS awaiting,
                       (SELECT count(*) FROM bookings b JOIN rooms r ON r.id = b.room_id
                        WHERE r.venue_id = v.id AND b.kind <> 'BLOCK'
                          AND lower(b.period) >= :dayStart AND lower(b.period) < :dayEnd
                          AND (b.status IN ('CONFIRMED', 'COMPLETED')
                               OR (b.status = 'PENDING' AND b.expires_at > :now))) AS today_bookings,
                       (SELECT count(*) FROM bookings b JOIN rooms r ON r.id = b.room_id
                        WHERE r.venue_id = v.id AND b.status = 'PENDING' AND b.expires_at > :now) AS pending_bookings,
                       (SELECT count(*) FROM rooms r WHERE r.venue_id = v.id AND r.active) AS active_rooms,
                       (SELECT count(*) FROM rooms r WHERE r.venue_id = v.id) AS total_rooms,
                       %s AS avatar_key
                FROM venues v
                LEFT JOIN venue_pages vp ON vp.venue_id = v.id
                WHERE v.owner_id = :userId AND v.status <> 'MERGED'
                ORDER BY v.name
                """.formatted(VenueAvatarRepository.SHOWN_KEY))
                .param("userId", userId)
                .param("dayStart", dayStart)
                .param("dayEnd", dayEnd)
                .param("now", now)
                .query((rs, i) -> new OwnedVenue(rs.getLong("id"), rs.getString("name"), rs.getString("slug"),
                        rs.getString("status"), rs.getString("address"), rs.getLong("awaiting"),
                        rs.getLong("today_bookings"), rs.getLong("pending_bookings"), rs.getLong("active_rooms"),
                        rs.getLong("total_rooms"), AvatarView.urlOf(rs.getLong("id"), rs.getString("avatar_key"))))
                .list();
    }

    public record VenueHead(long id, String slug, String name, String status, int dataVersion,
            boolean onlineBooking) {
    }

    public java.util.Optional<VenueHead> head(long venueId) {
        return jdbc.sql("""
                SELECT id, slug, name, status, data_version, accepts_online_booking FROM venues WHERE id = ?
                """)
                .param(venueId)
                .query((rs, i) -> new VenueHead(rs.getLong("id"), rs.getString("slug"), rs.getString("name"),
                        rs.getString("status"), rs.getInt("data_version"), rs.getBoolean("accepts_online_booking")))
                .optional();
    }

    public void setOnlineBooking(long venueId, boolean on) {
        jdbc.sql("UPDATE venues SET accepts_online_booking = ? WHERE id = ?").params(on, venueId).update();
    }

    /** Bumps {@code data_version} only if it still matches (also locks the row); false = someone saved first. */
    public boolean bumpIfVersion(long venueId, int expected) {
        return jdbc.sql("""
                UPDATE venues SET data_version = data_version + 1
                WHERE id = ? AND data_version = ? AND status <> 'MERGED'
                """)
                .params(venueId, expected).update() == 1;
    }

    public List<RoomTypeView> roomTypes(long venueId) {
        return jdbc.sql("""
                SELECT t.id, t.name, t.min_capacity, t.max_capacity,
                       EXISTS (SELECT 1 FROM price_rules r WHERE r.room_type_id = t.id)
                       OR EXISTS (SELECT 1 FROM rooms m WHERE m.room_type_id = t.id) AS in_use
                FROM room_types t WHERE t.venue_id = ? ORDER BY t.max_capacity, t.name
                """)
                .param(venueId)
                .query((rs, i) -> new RoomTypeView(rs.getLong("id"), rs.getString("name"), rs.getInt("min_capacity"),
                        rs.getInt("max_capacity"), rs.getBoolean("in_use")))
                .list();
    }

    public List<RoomView> rooms(long venueId) {
        return jdbc.sql("""
                SELECT m.id, m.name, t.name AS type_name, m.active,
                       EXISTS (SELECT 1 FROM bookings b WHERE b.room_id = m.id) AS has_bookings
                FROM rooms m JOIN room_types t ON t.id = m.room_type_id
                WHERE m.venue_id = ? ORDER BY m.name
                """)
                .param(venueId)
                .query((rs, i) -> new RoomView(rs.getLong("id"), rs.getString("name"), rs.getString("type_name"),
                        rs.getBoolean("active"), rs.getBoolean("has_bookings")))
                .list();
    }

    public long insertRoomType(long venueId, String name, int min, int max) {
        return jdbc.sql("INSERT INTO room_types (venue_id, name, min_capacity, max_capacity) VALUES (?, ?, ?, ?) RETURNING id")
                .params(venueId, name, min, max).query(Long.class).single();
    }

    public void updateRoomType(long id, String name, int min, int max) {
        jdbc.sql("UPDATE room_types SET name = ?, min_capacity = ?, max_capacity = ? WHERE id = ?")
                .params(name, min, max, id).update();
    }

    public void deleteRoomType(long id) {
        jdbc.sql("DELETE FROM room_types WHERE id = ?").param(id).update();
    }

    public long insertRoom(long venueId, long typeId, String name, boolean active) {
        return jdbc.sql("INSERT INTO rooms (venue_id, room_type_id, name, active) VALUES (?, ?, ?, ?) RETURNING id")
                .params(venueId, typeId, name, active).query(Long.class).single();
    }

    public void updateRoom(long id, long typeId, String name, boolean active) {
        jdbc.sql("UPDATE rooms SET room_type_id = ?, name = ?, active = ? WHERE id = ?")
                .params(typeId, name, active, id).update();
    }

    public void deleteRoom(long id) {
        jdbc.sql("DELETE FROM rooms WHERE id = ?").param(id).update();
    }

    /** Temporary names avoid UNIQUE (venue_id, name) clashes while rows swap names. */
    public void parkNames(String table, long venueId) {
        if (!"rooms".equals(table) && !"room_types".equals(table)) {
            throw new IllegalArgumentException(table);
        }
        jdbc.sql("UPDATE " + table + " SET name = '~' || id || '~' || name WHERE venue_id = ?").param(venueId).update();
    }

    public long awaitingCount(long venueId) {
        return jdbc.sql("SELECT count(*) FROM proposals WHERE venue_id = ? AND status = 'AWAITING_OWNER'")
                .param(venueId).query(Long.class).single();
    }

    public List<AwaitingRow> awaiting(long venueId, java.time.Duration escalateAfter) {
        return jdbc.sql("""
                SELECT p.id, p.target_type, p.source_id, p.created_at,
                       CASE p.target_type
                           WHEN 'PRICE_LIST' THEN 'Bảng giá: ' || jsonb_array_length(coalesce(p.content -> 'rules', '[]'::jsonb))
                                                  || ' dòng giá'
                           WHEN 'EVENT' THEN 'Sự kiện: ' || (p.content ->> 'title')
                           WHEN 'OPENING_HOURS' THEN 'Giờ mở cửa mới'
                       END AS summary
                FROM proposals p
                WHERE p.venue_id = ? AND p.status = 'AWAITING_OWNER'
                ORDER BY p.created_at, p.id
                """)
                .param(venueId)
                .query((rs, i) -> {
                    OffsetDateTime created = rs.getObject("created_at", OffsetDateTime.class);
                    return new AwaitingRow(rs.getLong("id"), rs.getString("target_type"), rs.getString("summary"),
                            (Long) rs.getObject("source_id"), created, created.plus(escalateAfter));
                })
                .list();
    }
}
