package vn.musicbox.owner.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.musicbox.owner.dto.OwnerDtos.MyRequest;
import vn.musicbox.owner.dto.OwnerDtos.RequestRow;

/**
 * Claims ({@code owner_claims}) and removal requests ({@code removal_requests}): same shape, two tables.
 * {@link Kind} only ever comes from code, so it is safe to put its table name into SQL.
 */
@Repository
public class OwnerRequestRepository {

    public enum Kind {
        CLAIM("owner_claims", "NULL", "r.message", "r.role"),
        REMOVAL("removal_requests", "r.scope", "r.reason", "NULL");

        final String table;
        final String scope;
        final String message;
        final String role;

        Kind(String table, String scope, String message, String role) {
            this.table = table;
            this.scope = scope;
            this.message = message;
            this.role = role;
        }
    }

    public record Locked(long id, long venueId, long userId, String status, String scope) {
    }

    private final JdbcClient jdbc;

    public OwnerRequestRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long insertClaim(long venueId, long userId, String role, List<String> evidenceKeys, String message) {
        return jdbc.sql("""
                INSERT INTO owner_claims (venue_id, user_id, role, evidence_keys, message)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """)
                .params(venueId, userId, role, evidenceKeys.toArray(String[]::new), message).query(Long.class).single();
    }

    public long insertRemoval(long venueId, long userId, String scope, String reason, List<String> evidenceKeys) {
        return jdbc.sql("""
                INSERT INTO removal_requests (venue_id, user_id, scope, reason, evidence_keys)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """)
                .params(venueId, userId, scope, reason, evidenceKeys.toArray(String[]::new)).query(Long.class).single();
    }

    public List<MyRequest> mine(Kind kind, long userId) {
        return jdbc.sql("""
                SELECT r.id, r.venue_id, v.name, v.slug, %s AS scope, r.status, r.review_note, r.created_at, r.reviewed_at
                FROM %s r JOIN venues v ON v.id = r.venue_id
                WHERE r.user_id = ? ORDER BY r.created_at DESC LIMIT 50
                """.formatted(kind.scope, kind.table))
                .param(userId)
                .query((rs, i) -> new MyRequest(rs.getLong("id"), rs.getLong("venue_id"), rs.getString("name"),
                        rs.getString("slug"), rs.getString("scope"), rs.getString("status"),
                        rs.getString("review_note"), rs.getObject("created_at", OffsetDateTime.class),
                        rs.getObject("reviewed_at", OffsetDateTime.class)))
                .list();
    }

    /** {@code status} null = all. Pending first, then newest. */
    public List<RequestRow> list(Kind kind, String status, int limit) {
        return jdbc.sql("""
                SELECT r.id, r.venue_id, v.name AS venue_name, v.slug, v.status AS venue_status, o.email AS owner_email,
                       r.user_id, u.email, u.display_name, u.phone, v.owner_id = r.user_id AS is_owner,
                       (SELECT count(*) FROM venues ov
                        WHERE ov.owner_id = r.user_id AND ov.status <> 'MERGED') AS user_venues,
                       %s AS scope, %s AS message, %s AS role, cardinality(r.evidence_keys) AS evidence_count,
                       r.status, r.review_note,
                       rv.email AS reviewer_email, r.created_at, r.reviewed_at
                FROM %s r
                JOIN venues v ON v.id = r.venue_id
                JOIN users u ON u.id = r.user_id
                LEFT JOIN users o ON o.id = v.owner_id
                LEFT JOIN users rv ON rv.id = r.reviewer_id
                WHERE (CAST(:status AS text) IS NULL OR r.status = :status)
                ORDER BY r.status = 'PENDING' DESC, r.created_at DESC
                LIMIT :limit
                """.formatted(kind.scope, kind.message, kind.role, kind.table))
                .param("status", status).param("limit", limit)
                .query((rs, i) -> new RequestRow(rs.getLong("id"), rs.getLong("venue_id"), rs.getString("venue_name"),
                        rs.getString("slug"), rs.getString("venue_status"), rs.getString("owner_email"),
                        rs.getLong("user_id"), rs.getString("email"), rs.getString("display_name"),
                        rs.getString("phone"), rs.getLong("user_venues"), rs.getBoolean("is_owner"), rs.getString("scope"),
                        rs.getString("message"), rs.getString("role"), rs.getInt("evidence_count"), rs.getString("status"),
                        rs.getString("review_note"), rs.getString("reviewer_email"),
                        rs.getObject("created_at", OffsetDateTime.class),
                        rs.getObject("reviewed_at", OffsetDateTime.class)))
                .list();
    }

    public long pending(Kind kind) {
        return jdbc.sql("SELECT count(*) FROM %s WHERE status = 'PENDING'".formatted(kind.table))
                .query(Long.class).single();
    }

    public Optional<Locked> lock(Kind kind, long id) {
        return jdbc.sql("""
                SELECT id, venue_id, user_id, status, %s AS scope FROM %s r WHERE id = ? FOR UPDATE
                """.formatted(kind.scope, kind.table))
                .param(id)
                .query((rs, i) -> new Locked(rs.getLong("id"), rs.getLong("venue_id"), rs.getLong("user_id"),
                        rs.getString("status"), rs.getString("scope")))
                .optional();
    }

    /** Evidence file {@code index} (0-based) of a request; empty when the request or the file does not exist. */
    public Optional<String> evidenceKey(Kind kind, long id, int index) {
        return jdbc.sql("SELECT evidence_keys[?] FROM %s WHERE id = ?".formatted(kind.table)).params(index + 1, id)
                .query(String.class).list().stream().filter(Objects::nonNull).findFirst();
    }

    public void review(Kind kind, long id, String status, long reviewerId, String note, OffsetDateTime at) {
        jdbc.sql("UPDATE %s SET status = ?, reviewer_id = ?, review_note = ?, reviewed_at = ? WHERE id = ?"
                .formatted(kind.table))
                .params(status, reviewerId, note, at, id).update();
    }

    /** Other pending claims for the venue, locked, to reject when one is approved. */
    public List<Locked> otherPendingClaims(long venueId, long exceptId) {
        return jdbc.sql("""
                SELECT id, venue_id, user_id, status FROM owner_claims
                WHERE venue_id = ? AND status = 'PENDING' AND id <> ? FOR UPDATE
                """)
                .params(venueId, exceptId)
                .query((rs, i) -> new Locked(rs.getLong("id"), rs.getLong("venue_id"), rs.getLong("user_id"),
                        rs.getString("status"), null))
                .list();
    }

    public record VenueLock(long id, String name, String status, Long ownerId) {
    }

    public Optional<VenueLock> lockVenue(long venueId) {
        return jdbc.sql("SELECT id, name, status, owner_id FROM venues WHERE id = ? FOR UPDATE")
                .param(venueId)
                .query((rs, i) -> new VenueLock(rs.getLong("id"), rs.getString("name"), rs.getString("status"),
                        (Long) rs.getObject("owner_id")))
                .optional();
    }

    public void setOwner(long venueId, long userId) {
        jdbc.sql("UPDATE venues SET owner_id = ? WHERE id = ?").params(userId, venueId).update();
    }

    public void hideVenue(long venueId) {
        jdbc.sql("UPDATE venues SET status = 'HIDDEN', data_version = data_version + 1 WHERE id = ?")
                .param(venueId).update();
    }

    /** Deletes current and upcoming events; returns their titles for the audit log. */
    public List<String> deleteCurrentEvents(long venueId, java.time.LocalDate today) {
        return jdbc.sql("DELETE FROM events WHERE venue_id = ? AND end_date >= ? RETURNING title")
                .params(venueId, today).query(String.class).list();
    }
}
