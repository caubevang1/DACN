package vn.musicbox.ingestion.worker;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.musicbox.ingestion.worker.PipelineRepository.NewProposal;
import vn.musicbox.job.Job;
import vn.musicbox.job.JobHandler;
import vn.musicbox.job.JobTypes;
import vn.musicbox.llm.LlmGateway;
import vn.musicbox.llm.LlmGateway.VenueBrief;
import vn.musicbox.llm.LlmResults.DuplicateVerdict;
import vn.musicbox.llm.Prompts;

/**
 * Duplicate scan: candidates are active venue pairs within 100 m or sharing a phone number.
 * Clearly similar names are proposed directly, clearly different ones skipped, the gray zone goes to the model.
 * Distant branches of one chain sharing a hotline are not duplicates.
 */
@Component
@Profile("worker")
public class ScanDuplicatesHandler implements JobHandler {

    public static final String RULES_VERSION = "dedup-rules-v1";
    static final double NEAR_METERS = 100;
    static final double SAME_NAME = 0.6;
    static final double DIFFERENT_NAME = 0.2;
    static final double MODEL_ONLY_MAX_CONFIDENCE = 0.6;

    private static final Logger log = LoggerFactory.getLogger(ScanDuplicatesHandler.class);

    private final JdbcClient jdbc;
    private final PipelineRepository repo;
    private final LlmGateway llm;
    private final Clock clock;

    public ScanDuplicatesHandler(JdbcClient jdbc, PipelineRepository repo, LlmGateway llm, Clock clock) {
        this.jdbc = jdbc;
        this.repo = repo;
        this.llm = llm;
        this.clock = clock;
    }

    @Override
    public String type() {
        return JobTypes.SCAN_DUPLICATES;
    }

    record Side(long id, String slug, String name, String address, String ward, String phone, String chain,
            boolean hasOwner, boolean hasPrice, int dataVersion) {
    }

    record Pair(Side a, Side b, Double distance, double similarity, boolean samePhone, boolean sameChain) {
    }

    /** MERGE proposal content: {@code mergeId} is merged into {@code keepId}. */
    public record MergeContent(long keepId, String keepSlug, String keepName, long mergeId, String mergeSlug,
            String mergeName, Long distanceMeters, double nameSimilarity, boolean samePhone, String reason) {
    }

    @Override
    public void handle(Job job) {
        int proposed = 0;
        for (Pair pair : candidates()) {
            if (pair.sameChain() && !(pair.distance() != null && pair.distance() <= NEAR_METERS)) {
                continue;   // another branch of the same chain sharing the hotline
            }
            Side keep = keeper(pair.a(), pair.b());
            Side merge = keep == pair.a() ? pair.b() : pair.a();
            String hash = "merge:" + Math.min(keep.id(), merge.id()) + ":" + Math.max(keep.id(), merge.id());
            if (repo.proposalExists("MERGE", hash)) {
                continue;   // already proposed (even if rejected): don't ask again
            }
            String model;
            String prompt;
            double confidence;
            String reason;
            if (pair.similarity() >= SAME_NAME) {
                model = "rules";
                prompt = RULES_VERSION;
                boolean near = pair.distance() != null && pair.distance() <= NEAR_METERS;
                confidence = near && pair.samePhone() ? 0.95 : 0.85;
                reason = "Tên gần giống nhau" + (near ? ", cách nhau " + Math.round(pair.distance()) + " m" : "")
                        + (pair.samePhone() ? ", trùng số điện thoại" : "");
            } else if (pair.similarity() < DIFFERENT_NAME && !pair.samePhone()) {
                continue;   // two different venues next to each other
            } else {
                DuplicateVerdict verdict = llm.judgeDuplicate(brief(pair.a()), brief(pair.b()),
                        pair.distance() == null ? -1 : pair.distance());
                if (verdict == null || !Boolean.TRUE.equals(verdict.same()) || PriceProposals.clamp(verdict.confidence()) < 0.5) {
                    log.info("Venues #{} and #{} not duplicates per model: {}", pair.a().id(), pair.b().id(),
                            verdict == null ? null : verdict.reason());
                    continue;
                }
                model = llm.model();
                prompt = Prompts.JUDGE_DUPLICATE;
                // without a shared phone the model only has name and location and its verdict varies between runs: cap it
                confidence = pair.samePhone() ? PriceProposals.clamp(verdict.confidence())
                        : Math.min(PriceProposals.clamp(verdict.confidence()), MODEL_ONLY_MAX_CONFIDENCE);
                reason = verdict.reason();
            }
            MergeContent content = new MergeContent(keep.id(), keep.slug(), keep.name(), merge.id(), merge.slug(),
                    merge.name(), pair.distance() == null ? null : Math.round(pair.distance()),
                    PriceProposals.round(pair.similarity()), pair.samePhone(), reason);
            if (repo.insertProposal(new NewProposal(job.id(), null, keep.id(), "MERGE", merge.id(), content,
                    PriceProposals.round(confidence), model, prompt, hash, keep.dataVersion())).isPresent()) {
                proposed++;
            }
        }
        log.info("Duplicate scan: {} new merge proposals", proposed);
    }

    /** Keep the venue with an owner, then one with prices, then the older one. */
    static Side keeper(Side a, Side b) {
        if (a.hasOwner() != b.hasOwner()) {
            return a.hasOwner() ? a : b;
        }
        if (a.hasPrice() != b.hasPrice()) {
            return a.hasPrice() ? a : b;
        }
        return a.id() < b.id() ? a : b;
    }

    private static VenueBrief brief(Side s) {
        return new VenueBrief(s.name(), s.address(), s.ward(), s.phone(), s.chain());
    }

    private List<Pair> candidates() {
        return jdbc.sql("""
                WITH v AS (
                    -- compare brand names without the common words ("music box", "karaoke"...)
                    SELECT v.id, v.slug, v.name,
                           coalesce(nullif(btrim(regexp_replace(search_text(v.name),
                               '\\m(music ?box|karaoke|phong hat|box)\\M', ' ', 'g')), ''), search_text(v.name)) AS sname,
                           v.location, v.chain_id, c.name AS chain,
                           coalesce(v.address_norm, v.address_raw) AS address, v.ward, v.phone, v.data_version,
                           v.owner_id IS NOT NULL AS has_owner,
                           price_list_on(v.id, :today) IS NOT NULL AS has_price,
                           nullif(regexp_replace(regexp_replace(coalesce(v.phone, ''), '\\D', '', 'g'), '^84', '0'), '') AS phone_norm
                    FROM venues v LEFT JOIN chains c ON c.id = v.chain_id
                    WHERE v.status = 'ACTIVE')
                SELECT a.id AS a_id, a.slug AS a_slug, a.name AS a_name, a.address AS a_address, a.ward AS a_ward,
                       a.phone AS a_phone, a.chain AS a_chain, a.has_owner AS a_owner, a.has_price AS a_price,
                       a.data_version AS a_version,
                       b.id AS b_id, b.slug AS b_slug, b.name AS b_name, b.address AS b_address, b.ward AS b_ward,
                       b.phone AS b_phone, b.chain AS b_chain, b.has_owner AS b_owner, b.has_price AS b_price,
                       b.data_version AS b_version,
                       CASE WHEN a.location IS NOT NULL AND b.location IS NOT NULL
                            THEN ST_Distance(a.location, b.location) END AS distance,
                       similarity(a.sname, b.sname) AS sim,
                       coalesce(a.phone_norm = b.phone_norm, false) AS same_phone,
                       coalesce(a.chain_id = b.chain_id, false) AS same_chain
                FROM v a JOIN v b ON a.id < b.id
                WHERE (a.location IS NOT NULL AND b.location IS NOT NULL AND ST_DWithin(a.location, b.location, :near))
                   OR a.phone_norm = b.phone_norm
                ORDER BY a.id, b.id
                """)
                .param("today", LocalDate.now(clock)).param("near", NEAR_METERS)
                .query((rs, i) -> new Pair(
                        new Side(rs.getLong("a_id"), rs.getString("a_slug"), rs.getString("a_name"),
                                rs.getString("a_address"), rs.getString("a_ward"), rs.getString("a_phone"),
                                rs.getString("a_chain"), rs.getBoolean("a_owner"), rs.getBoolean("a_price"),
                                rs.getInt("a_version")),
                        new Side(rs.getLong("b_id"), rs.getString("b_slug"), rs.getString("b_name"),
                                rs.getString("b_address"), rs.getString("b_ward"), rs.getString("b_phone"),
                                rs.getString("b_chain"), rs.getBoolean("b_owner"), rs.getBoolean("b_price"),
                                rs.getInt("b_version")),
                        (Double) rs.getObject("distance"), rs.getDouble("sim"), rs.getBoolean("same_phone"),
                        rs.getBoolean("same_chain")))
                .list();
    }
}
