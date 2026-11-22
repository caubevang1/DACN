package vn.musicbox.shared.audit;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Ghi nhật ký thay đổi của quản trị viên, chủ quán và các thao tác bảo mật tài khoản.
 * Ghi trong cùng giao dịch với thay đổi (MANDATORY): thay đổi bị hủy thì nhật ký cũng bị hủy.
 */
@Service
public class AuditService {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public AuditService(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long actorId, String action, String entityType, Long entityId, Object before, Object after) {
        jdbc.sql("""
                INSERT INTO audit_log (actor_id, action, entity_type, entity_id, before, after)
                VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb)
                """)
                .params(actorId, action, entityType, entityId, toJson(before), toJson(after))
                .update();
    }

    @Transactional(readOnly = true)
    public List<AuditEntry> latest(String entityType, int limit, int offset) {
        return jdbc.sql("""
                SELECT a.id, a.actor_id, u.email AS actor_email, a.action, a.entity_type, a.entity_id,
                       a.before::text AS before, a.after::text AS after, a.created_at
                FROM audit_log a LEFT JOIN users u ON u.id = a.actor_id
                WHERE (CAST(? AS text) IS NULL OR a.entity_type = ?)
                ORDER BY a.created_at DESC, a.id DESC
                LIMIT ? OFFSET ?
                """)
                .params(entityType, entityType, limit, offset)
                .query((rs, i) -> new AuditEntry(
                        rs.getLong("id"),
                        (Long) rs.getObject("actor_id"),
                        rs.getString("actor_email"),
                        rs.getString("action"),
                        rs.getString("entity_type"),
                        (Long) rs.getObject("entity_id"),
                        parse(rs.getString("before")),
                        parse(rs.getString("after")),
                        rs.getObject("created_at", OffsetDateTime.class)))
                .list();
    }

    private String toJson(Object value) {
        return value == null ? null : json.writeValueAsString(value);
    }

    private JsonNode parse(String value) {
        return value == null ? null : json.readTree(value);
    }

    public record AuditEntry(long id, Long actorId, String actorEmail, String action, String entityType,
            Long entityId, JsonNode before, JsonNode after, OffsetDateTime createdAt) {
    }
}
