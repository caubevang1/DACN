package vn.musicbox.ingestion.worker;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.json.JsonMapper;

/** Worker queries. musicbox_worker reads official data and writes only proposals and source results. */
@Repository
public class PipelineRepository {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public PipelineRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** {@code fileKey}: the first image; {@code moreFileKeys}: the rest of an owner post's images, in order. */
    public record SourceRow(long id, Long venueId, String kind, String channel, String url, String fileKey,
            List<String> moreFileKeys, String contentText, OffsetDateTime postedAt, OffsetDateTime collectedAt) {

        public List<String> fileKeys() {
            if (fileKey == null) {
                return List.of();
            }
            List<String> all = new ArrayList<>(List.of(fileKey));
            all.addAll(moreFileKeys);
            return List.copyOf(all);
        }
    }

    public record VenueRow(long id, String slug, String name, String addressRaw, String addressNorm, String ward,
            Double lat, Double lng, String phone, String status, int dataVersion, String chain, Long ownerId) {

        public String address() {
            return addressNorm != null ? addressNorm : addressRaw;
        }
    }

    /** Pending proposal; {@code content} is stored as jsonb. */
    public record NewProposal(Long jobId, Long sourceId, long venueId, String targetType, Long targetId,
            Object content, double confidence, String model, String promptVersion, String inputHash,
            int baseVersion) {
    }

    public Optional<SourceRow> source(long id) {
        return jdbc.sql("""
                SELECT id, venue_id, kind, channel, url, file_key, more_file_keys, content_text, posted_at,
                       collected_at
                FROM sources WHERE id = ?
                """)
                .param(id)
                .query((rs, i) -> new SourceRow(rs.getLong("id"), (Long) rs.getObject("venue_id"),
                        rs.getString("kind"), rs.getString("channel"), rs.getString("url"), rs.getString("file_key"),
                        List.of((String[]) rs.getArray("more_file_keys").getArray()), rs.getString("content_text"), rs.getObject("posted_at", OffsetDateTime.class),
                        rs.getObject("collected_at", OffsetDateTime.class)))
                .optional();
    }

    public Optional<VenueRow> venue(long id) {
        return jdbc.sql("""
                SELECT v.id, v.slug, v.name, v.address_raw, v.address_norm, v.ward,
                       ST_Y(v.location::geometry) AS lat, ST_X(v.location::geometry) AS lng,
                       v.phone, v.status, v.data_version, c.name AS chain, v.owner_id
                FROM venues v LEFT JOIN chains c ON c.id = v.chain_id
                WHERE v.id = ?
                """)
                .param(id)
                .query((rs, i) -> new VenueRow(rs.getLong("id"), rs.getString("slug"), rs.getString("name"),
                        rs.getString("address_raw"), rs.getString("address_norm"), rs.getString("ward"),
                        (Double) rs.getObject("lat"), (Double) rs.getObject("lng"), rs.getString("phone"),
                        rs.getString("status"), rs.getInt("data_version"), rs.getString("chain"),
                        (Long) rs.getObject("owner_id")))
                .optional();
    }

    /** Inserts a PENDING proposal; skipped on duplicate (type, input, prompt version). */
    public Optional<Long> insertProposal(NewProposal p) {
        return insertProposal(p, "PENDING");
    }

    /** {@code status}: PENDING (admin queue) or AWAITING_OWNER (the owner confirms). */
    public Optional<Long> insertProposal(NewProposal p, String status) {
        return jdbc.sql("""
                INSERT INTO proposals (job_id, source_id, venue_id, target_type, target_id, content, confidence,
                                       model, prompt_version, input_hash, base_version, status)
                VALUES (:job, :source, :venue, :type, :target, CAST(:content AS jsonb), :confidence,
                        :model, :prompt, :hash, :base, :status)
                ON CONFLICT (target_type, input_hash, prompt_version) DO NOTHING
                RETURNING id
                """)
                .param("job", p.jobId())
                .param("source", p.sourceId())
                .param("venue", p.venueId())
                .param("type", p.targetType())
                .param("target", p.targetId())
                .param("content", json.writeValueAsString(p.content()))
                .param("confidence", (float) p.confidence())
                .param("model", p.model())
                .param("prompt", p.promptVersion())
                .param("hash", p.inputHash())
                .param("base", p.baseVersion())
                .param("status", status)
                .query(Long.class)
                .optional();
    }

    public boolean proposalExists(String targetType, String inputHash) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM proposals WHERE target_type = ? AND input_hash = ?)")
                .params(targetType, inputHash).query(Boolean.class).single();
    }

    /** CHANGED / NO_NEW_INFO / IRRELEVANT. */
    public void setSourceResult(long sourceId, String result) {
        jdbc.sql("UPDATE sources SET result = ? WHERE id = ?").params(result, sourceId).update();
    }

    /** Event already exists (type, start date, unaccented title) or is already proposed. */
    public boolean eventKnown(long venueId, String type, String title, LocalDate start) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM events
                               WHERE venue_id = :venue AND type = :type AND start_date = :start
                                 AND search_text(title) = search_text(:title))
                    OR EXISTS (SELECT 1 FROM proposals
                               WHERE venue_id = :venue AND target_type = 'EVENT'
                                 AND status IN ('PENDING', 'AWAITING_OWNER')
                                 AND content ->> 'type' = :type AND content ->> 'startDate' = CAST(:start AS text)
                                 AND search_text(content ->> 'title') = search_text(:title))
                """)
                .param("venue", venueId).param("type", type).param("start", start).param("title", title)
                .query(Boolean.class).single();
    }
}
