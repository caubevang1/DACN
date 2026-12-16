package vn.musicbox.review.repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vn.musicbox.pricing.dto.PriceDraft.RoomTypeDraft;
import vn.musicbox.pricing.service.PriceRuleChecker;
import vn.musicbox.review.dto.ProposalDtos.ProposalPage;
import vn.musicbox.review.dto.ProposalDtos.ProposalRow;
import vn.musicbox.review.dto.ProposalDtos.SourceBrief;
import vn.musicbox.review.dto.ProposalDtos.VenueBrief;
import vn.musicbox.venue.dto.VenueDtos.EventView;

/** Reads the proposal queue and writes official data on approval (API server only). */
@Repository
public class ProposalRepository {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public ProposalRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public record ProposalRecord(long id, String type, String status, long venueId, Long sourceId, Long jobId,
            Long targetId, JsonNode content, Double confidence, String model, String promptVersion, Integer baseVersion,
            OffsetDateTime createdAt, String reviewNote, String reviewerEmail, OffsetDateTime reviewedAt) {

        public boolean open() {
            return "PENDING".equals(status) || "AWAITING_OWNER".equals(status);
        }
    }

    /** sort: "confidence" (highest first) or "newest". */
    public ProposalPage page(String status, String type, String sort, int page, int size) {
        String where = """
                WHERE (CAST(:status AS text) IS NULL OR p.status = :status)
                  AND (CAST(:type AS text) IS NULL OR p.target_type = :type)
                """;
        long total = jdbc.sql("SELECT count(*) FROM proposals p " + where)
                .param("status", status).param("type", type)
                .query(Long.class).single();
        List<ProposalRow> items = jdbc.sql("""
                SELECT p.id, p.target_type, p.status, p.confidence, p.venue_id, v.name AS venue_name,
                       v.slug AS venue_slug, p.source_id, s.kind AS source_kind, p.model, p.created_at, p.reviewed_at,
                       CASE p.target_type
                           WHEN 'PRICE_LIST' THEN jsonb_array_length(coalesce(p.content -> 'rules', '[]'::jsonb))
                                                  || ' dòng giá, '
                                                  || jsonb_array_length(coalesce(p.content -> 'roomTypes', '[]'::jsonb))
                                                  || ' loại phòng'
                           WHEN 'EVENT' THEN p.content ->> 'title'
                           WHEN 'OPENING_HOURS' THEN 'Giờ mở cửa mới: '
                                                  || jsonb_array_length(coalesce(p.content -> 'hours', '[]'::jsonb))
                                                  || ' khung giờ'
                           WHEN 'ADDRESS' THEN p.content ->> 'address'
                           WHEN 'MERGE' THEN 'Gộp "' || (p.content ->> 'mergeName') || '" vào "'
                                             || (p.content ->> 'keepName') || '"'
                       END AS summary,
                       jsonb_array_length(coalesce(p.content -> 'warnings', '[]'::jsonb)) AS warnings
                FROM proposals p
                JOIN venues v ON v.id = p.venue_id
                LEFT JOIN sources s ON s.id = p.source_id
                """ + where + " ORDER BY " + orderBy(sort) + " LIMIT :size OFFSET :offset")
                .param("status", status).param("type", type)
                .param("size", size).param("offset", page * size)
                .query((rs, i) -> new ProposalRow(rs.getLong("id"), rs.getString("target_type"),
                        rs.getString("status"), (Double) toDouble(rs.getObject("confidence")), rs.getLong("venue_id"),
                        rs.getString("venue_name"), rs.getString("venue_slug"), (Long) rs.getObject("source_id"),
                        rs.getString("source_kind"), rs.getString("model"), rs.getString("summary"),
                        rs.getInt("warnings"), rs.getObject("created_at", OffsetDateTime.class),
                        rs.getObject("reviewed_at", OffsetDateTime.class)))
                .list();
        Map<String, Long> pending = jdbc.sql("""
                SELECT target_type, count(*) AS n FROM proposals
                WHERE status IN ('PENDING', 'AWAITING_OWNER') GROUP BY target_type
                """)
                .query((rs, i) -> Map.entry(rs.getString("target_type"), rs.getLong("n")))
                .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        return new ProposalPage(items, total, page, size, pending);
    }

    /**
     * Pending ids for "approve all", highest confidence first; {@code type} null = every type. Events come last: each
     * approval bumps the venue version, which would make the venue's other proposals stale but never its events.
     */
    public record Candidate(long id, boolean held) {
    }

    public List<Candidate> pendingCandidates(String type) {
        // Skip common blockers in one query. The limit applies to eligible items, not the front of the queue.
        return jdbc.sql("""
                SELECT p.id, (v.status = 'MERGED' OR p.target_type = 'MERGE'
                    OR (p.target_type <> 'EVENT' AND p.base_version IS NOT NULL AND p.base_version <> v.data_version)
                    OR CASE WHEN jsonb_typeof(p.content->'warnings') = 'array'
                            THEN jsonb_array_length(p.content->'warnings') > 0 ELSE false END) AS held
                FROM proposals p JOIN venues v ON v.id = p.venue_id
                WHERE p.status = 'PENDING' AND (CAST(:type AS text) IS NULL OR p.target_type = :type)
                """ + " ORDER BY p.target_type = 'EVENT', " + orderBy("confidence"))
                .param("type", type)
                .query((rs, i) -> new Candidate(rs.getLong("id"), rs.getBoolean("held"))).list();
    }

    private static String orderBy(String sort) {
        return "newest".equals(sort) ? "p.created_at DESC, p.id DESC" : "p.confidence DESC NULLS LAST, p.id";
    }

    public Optional<ProposalRecord> find(long id, boolean lock) {
        return jdbc.sql("""
                SELECT p.id, p.target_type, p.status, p.venue_id, p.source_id, p.job_id, p.target_id,
                       p.content::text AS content,
                       p.confidence, p.model, p.prompt_version, p.base_version, p.created_at, p.review_note,
                       u.email AS reviewer_email, p.reviewed_at
                FROM proposals p LEFT JOIN users u ON u.id = p.reviewer_id
                WHERE p.id = ?
                """ + (lock ? " FOR UPDATE OF p" : ""))
                .param(id)
                .query((rs, i) -> new ProposalRecord(rs.getLong("id"), rs.getString("target_type"),
                        rs.getString("status"), rs.getLong("venue_id"), (Long) rs.getObject("source_id"),
                        (Long) rs.getObject("job_id"), (Long) rs.getObject("target_id"), json.readTree(rs.getString("content")),
                        toDouble(rs.getObject("confidence")), rs.getString("model"), rs.getString("prompt_version"),
                        (Integer) rs.getObject("base_version"), rs.getObject("created_at", OffsetDateTime.class),
                        rs.getString("review_note"), rs.getString("reviewer_email"),
                        rs.getObject("reviewed_at", OffsetDateTime.class)))
                .optional();
    }

    /** Venue info; {@code lock} locks the row until the approval transaction ends. */
    public Optional<VenueBrief> venue(long id, boolean lock) {
        return jdbc.sql("""
                SELECT v.id, v.slug, v.name, coalesce(v.address_norm, v.address_raw) AS address, v.ward,
                       ST_Y(v.location::geometry) AS lat, ST_X(v.location::geometry) AS lng, v.phone, v.status,
                       v.data_version, vp.page_url, u.email AS owner_email
                FROM venues v
                LEFT JOIN venue_pages vp ON vp.venue_id = v.id
                LEFT JOIN users u ON u.id = v.owner_id
                WHERE v.id = ?
                """ + (lock ? " FOR UPDATE OF v" : ""))
                .param(id)
                .query((rs, i) -> new VenueBrief(rs.getLong("id"), rs.getString("slug"), rs.getString("name"),
                        rs.getString("address"), rs.getString("ward"), (Double) rs.getObject("lat"),
                        (Double) rs.getObject("lng"), rs.getString("phone"), rs.getString("status"),
                        rs.getInt("data_version"), rs.getString("page_url"), rs.getString("owner_email")))
                .optional();
    }

    /** {@code officialFanpage} is false here; the caller computes it from the venue's fanpage. */
    public Optional<SourceBrief> source(long id) {
        return jdbc.sql("""
                SELECT id, kind, channel, url, content_text, posted_at, collected_at, file_key IS NOT NULL AS has_file
                FROM sources WHERE id = ?
                """)
                .param(id)
                .query((rs, i) -> new SourceBrief(rs.getLong("id"), rs.getString("kind"), rs.getString("channel"),
                        rs.getString("url"), rs.getString("content_text"),
                        rs.getObject("posted_at", OffsetDateTime.class),
                        rs.getObject("collected_at", OffsetDateTime.class), rs.getBoolean("has_file"), false))
                .optional();
    }

    public List<EventView> activeEvents(long venueId, LocalDate today) {
        return jdbc.sql("""
                SELECT e.id, e.type, e.title, e.conditions, e.start_date, e.end_date, e.end_guessed, s.url, s.channel
                FROM events e LEFT JOIN sources s ON s.id = e.source_id
                WHERE e.venue_id = ? AND e.end_date >= ?
                ORDER BY e.start_date, e.id
                """)
                .params(venueId, today)
                .query((rs, i) -> new EventView(rs.getLong("id"), rs.getString("type"), rs.getString("title"),
                        rs.getString("conditions"), rs.getObject("start_date", LocalDate.class),
                        rs.getObject("end_date", LocalDate.class), rs.getBoolean("end_guessed"), rs.getString("url"),
                        rs.getString("channel")))
                .list();
    }

    public boolean venueHasOwner(long venueId) {
        return jdbc.sql("SELECT owner_id IS NOT NULL FROM venues WHERE id = ?").param(venueId)
                .query(Boolean.class).single();
    }

    public void markReviewed(long id, String status, long reviewerId, String note, OffsetDateTime at) {
        jdbc.sql("""
                UPDATE proposals SET status = :status, reviewer_id = :reviewer, reviewed_at = :at, review_note = :note
                WHERE id = :id
                """)
                .param("status", status).param("reviewer", reviewerId).param("at", at).param("note", note)
                .param("id", id)
                .update();
    }

    public void bumpVenue(long venueId) {
        jdbc.sql("UPDATE venues SET data_version = data_version + 1 WHERE id = ?").param(venueId).update();
    }

    // ---------------------------------------------------------------- price lists

    /** Creates new room types and updates known capacities; returns ids by normalized name. */
    public Map<String, Long> upsertRoomTypes(long venueId, List<RoomTypeDraft> types) {
        record Existing(long id, String name, int min, int max) {
        }
        Map<String, Existing> existing = new HashMap<>();
        jdbc.sql("SELECT id, name, min_capacity, max_capacity FROM room_types WHERE venue_id = ?")
                .param(venueId)
                .query((rs, i) -> new Existing(rs.getLong("id"), rs.getString("name"), rs.getInt("min_capacity"),
                        rs.getInt("max_capacity")))
                .list()
                .forEach(e -> existing.put(PriceRuleChecker.key(e.name()), e));
        Map<String, Long> ids = new LinkedHashMap<>();
        for (RoomTypeDraft t : types) {
            String key = PriceRuleChecker.key(t.name());
            Existing e = existing.get(key);
            if (e != null) {
                if (e.min() != t.minCapacity() || e.max() != t.maxCapacity()) {
                    jdbc.sql("UPDATE room_types SET min_capacity = ?, max_capacity = ? WHERE id = ?")
                            .params(t.minCapacity(), t.maxCapacity(), e.id()).update();
                }
                ids.put(key, e.id());
            } else {
                long id = jdbc.sql("""
                        INSERT INTO room_types (venue_id, name, min_capacity, max_capacity)
                        VALUES (?, ?, ?, ?) RETURNING id
                        """)
                        .params(venueId, t.name(), t.minCapacity(), t.maxCapacity())
                        .query(Long.class).single();
                ids.put(key, id);
            }
        }
        return ids;
    }

    /** Removal retires all prices, including future changes. */
    public Optional<Long> supersedeActive(long venueId) {
        return retirePrices(venueId, null, null);
    }

    /** For a future change only replace that same day. Today's update retires all elapsed overrides. */
    public Optional<Long> retirePrices(long venueId, LocalDate today, LocalDate scheduledDay) {
        String condition = scheduledDay != null ? " AND effective_from = :scheduled"
                : today != null ? " AND effective_from <= :today" : "";
        return jdbc.sql("""
                WITH retired AS (
                    UPDATE price_lists SET status = 'SUPERSEDED'
                    WHERE venue_id = :venue AND status IN ('ACTIVE','SCHEDULED')
                """ + condition + """
                    RETURNING id, effective_from
                )
                SELECT id FROM retired ORDER BY effective_from DESC, id DESC LIMIT 1
                """)
                .param("venue", venueId).param("scheduled", scheduledDay).param("today", today)
                .query(Long.class).optional();
    }

    public long insertPriceList(long venueId, Long sourceId, String origin, LocalDate effectiveFrom,
            LocalDate confirmedAt, boolean scheduled) {
        return jdbc.sql("""
                INSERT INTO price_lists (venue_id, source_id, origin, status, effective_from, confirmed_at)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """)
                .params(venueId, sourceId, origin, scheduled ? "SCHEDULED" : "ACTIVE", effectiveFrom, confirmedAt)
                .query(Long.class).single();
    }

    public void insertRule(long priceListId, long roomTypeId, List<Integer> days, LocalTime start, LocalTime end,
            int pricePerHour, boolean unitGuessed) {
        String dayGroup = days.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}"));
        jdbc.sql("""
                INSERT INTO price_rules (price_list_id, room_type_id, day_group, start_time, end_time,
                                         price_per_hour, unit_guessed)
                VALUES (?, ?, CAST(? AS smallint[]), ?, ?, ?, ?)
                """)
                .params(priceListId, roomTypeId, dayGroup, start, end, pricePerHour, unitGuessed)
                .update();
    }

    // ---------------------------------------------------------------- events, address, merge

    public long insertEvent(long venueId, Long sourceId, String type, String title, String conditions,
            LocalDate start, LocalDate end, boolean endGuessed) {
        return jdbc.sql("""
                INSERT INTO events (venue_id, source_id, type, title, conditions, start_date, end_date, end_guessed)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """)
                .params(venueId, sourceId, type, title, conditions, start, end, endGuessed)
                .query(Long.class).single();
    }

    public void updateAddress(long venueId, String address, double lat, double lng) {
        jdbc.sql("""
                UPDATE venues SET address_norm = :address,
                                  location = ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography,
                                  data_version = data_version + 1
                WHERE id = :id
                """)
                .param("address", address).param("lat", lat).param("lng", lng).param("id", venueId)
                .update();
    }

    public void mergeInto(long mergeId, long keepId) {
        jdbc.sql("""
                UPDATE venues SET status = 'MERGED', merged_into_id = :keep, data_version = data_version + 1
                WHERE id = :merge
                """)
                .param("keep", keepId).param("merge", mergeId)
                .update();
    }

    private static Double toDouble(Object value) {
        return value == null ? null : Math.round(((Number) value).doubleValue() * 100) / 100.0;
    }
}
