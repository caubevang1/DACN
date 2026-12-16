package vn.musicbox.review.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.NullNode;
import vn.musicbox.venue.dto.HourRange;
import vn.musicbox.venue.dto.OpeningHoursDraft;
import vn.musicbox.venue.repository.OpeningHoursRepository;
import vn.musicbox.venue.service.OpeningHoursRules;
import vn.musicbox.ingestion.geo.GeoMath;
import vn.musicbox.ingestion.worker.GeocodeVenueHandler;
import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.pricing.repository.PriceReadRepository;
import vn.musicbox.pricing.repository.PriceReadRepository.ActivePrice;
import vn.musicbox.pricing.service.PriceRuleChecker;
import vn.musicbox.ingestion.worker.Hashes;
import vn.musicbox.review.dto.ProposalDtos.ApprovalItem;
import vn.musicbox.review.dto.ProposalDtos.ApproveAllPreview;
import vn.musicbox.review.dto.ProposalDtos.ApproveRequest;
import vn.musicbox.review.dto.ProposalDtos.ProposalDetail;
import vn.musicbox.review.dto.ProposalDtos.ProposalPage;
import vn.musicbox.review.dto.ProposalDtos.ReviewResult;
import vn.musicbox.review.dto.ProposalDtos.SourceBrief;
import vn.musicbox.review.dto.ProposalDtos.VenueBrief;
import vn.musicbox.review.repository.ProposalRepository;
import vn.musicbox.review.repository.ProposalRepository.ProposalRecord;
import vn.musicbox.review.service.OfficialWriter.EventDraft;
import vn.musicbox.review.service.OfficialWriter.PublishedPrice;
import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.shared.exception.ApiException;

/**
 * Proposal review. Each approval is one transaction: lock proposal and venue, check the venue version,
 * write official data, bump {@code data_version}, audit.
 * 30-day rule: owner prices posted or confirmed within 30 days are not overwritten by other sources,
 * except a newer post on the venue's official fanpage; otherwise the proposal is rejected with a reason.
 */
@Service
public class ProposalService {

    public static final int OWNER_PROTECTION_DAYS = 30;
    /** Below this the admin is warned before approving in bulk; the queue shows green from here up. */
    static final double LOW_CONFIDENCE = 0.85;
    private static final Set<String> OWNER_ORIGINS = Set.of("OWNER", "OWNER_CONFIRMED");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ProposalRepository repo;
    private final PriceReadRepository prices;
    private final OfficialWriter writer;
    private final OpeningHoursRepository hours;
    private final AuditService audit;
    private final JsonMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;

    public ProposalService(ProposalRepository repo, PriceReadRepository prices, OfficialWriter writer,
            OpeningHoursRepository hours, AuditService audit, JsonMapper json, TransactionTemplate tx, Clock clock) {
        this.hours = hours;
        this.repo = repo;
        this.prices = prices;
        this.writer = writer;
        this.audit = audit;
        this.json = json;
        this.tx = tx;
        this.clock = clock;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AddressDraft(String address, Double lat, Double lng) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MergeDraft(Long keepId, Long mergeId) {
    }

    public ProposalPage list(String status, String type, String sort, int page, int size) {
        return repo.page(status, type, sort, page, size);
    }

    public ProposalDetail detail(long id) {
        return tx.execute(s -> {
            ProposalRecord p = repo.find(id, false).orElseThrow(ProposalService::notFound);
            VenueBrief venue = repo.venue(p.venueId(), false).orElseThrow(ProposalService::notFound);
            SourceBrief source = source(p, venue);
            JsonNode current = NullNode.getInstance();
            List<String> problems = List.of();
            String guard = null;
            switch (p.type()) {
                case "PRICE_LIST" -> {
                    PriceDraft draft = parse(p.content(), PriceDraft.class);
                    var target = prices.priceForChange(venue.id(), draft.effectiveFrom());
                    current = target.<JsonNode>map(a -> json.valueToTree(a.draft())).orElse(NullNode.getInstance());
                    problems = PriceRuleChecker.check(draft, prices.roomTypes(venue.id())).problems();
                    guard = p.open() ? ownerGuard(target, source) : null;
                }
                case "ADDRESS" -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("address", venue.address());
                    m.put("ward", venue.ward());
                    m.put("lat", venue.lat());
                    m.put("lng", venue.lng());
                    current = json.valueToTree(m);
                }
                case "EVENT" -> current = json.valueToTree(
                        Map.of("events", repo.activeEvents(venue.id(), LocalDate.now(clock))));
                case "OPENING_HOURS" -> {
                    current = json.valueToTree(Map.of("hours", hours.list(venue.id())));
                    OpeningHoursDraft draft = parse(p.content(), OpeningHoursDraft.class);
                    problems = OpeningHoursRules.problems(draft.hours() == null ? List.of() : draft.hours());
                }
                case "MERGE" -> {
                    MergeDraft m = parse(p.content(), MergeDraft.class);
                    Map<String, Object> pair = new LinkedHashMap<>();
                    pair.put("keep", m.keepId() == null ? null : repo.venue(m.keepId(), false).orElse(null));
                    pair.put("merge", m.mergeId() == null ? null : repo.venue(m.mergeId(), false).orElse(null));
                    current = json.valueToTree(pair);
                }
                default -> {
                }
            }
            boolean stale = p.baseVersion() != null && p.baseVersion() != venue.dataVersion();
            return new ProposalDetail(p.id(), p.type(), p.status(), p.confidence(), p.model(), p.promptVersion(),
                    p.jobId(), p.baseVersion(), p.createdAt(), p.reviewNote(), p.reviewerEmail(), p.reviewedAt(), venue, source,
                    p.content(), current, problems, guard, stale);
        });
    }

    public ReviewResult approve(long actorId, long id, ApproveRequest req) {
        record Outcome(ReviewResult result, String autoRejected) {
        }
        Outcome outcome = tx.execute(s -> {
            ProposalRecord p = lockOpen(id);
            VenueBrief venue = repo.venue(p.venueId(), true).orElseThrow(ProposalService::notFound);
            if ("MERGED".equals(venue.status())) {
                throw ApiException.conflict("VENUE_MERGED", "Quán đã được gộp vào quán khác; đề xuất không còn áp dụng");
            }
            if (req.venueVersion() != venue.dataVersion()) {
                throw ApiException.conflict("VENUE_VERSION_CONFLICT",
                        "Dữ liệu quán vừa thay đổi; tải lại trang để xem phần so sánh mới rồi duyệt lại");
            }
            JsonNode content = req.content() != null && !req.content().isNull() ? req.content() : p.content();
            boolean edited = req.content() != null && !req.content().isNull();
            OffsetDateTime now = OffsetDateTime.now(clock);
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("type", p.type());
            after.put("venueId", venue.id());
            after.put("edited", edited);
            Long createdId = null;

            switch (p.type()) {
                case "PRICE_LIST" -> {
                    SourceBrief source = source(p, venue);
                    PriceDraft draft = parse(content, PriceDraft.class);
                    String guard = ownerGuard(prices.priceForChange(venue.id(), draft.effectiveFrom()), source);
                    if (guard != null) {
                        repo.markReviewed(p.id(), "REJECTED", actorId, guard, now);
                        audit.record(actorId, "PROPOSAL_REJECTED", "proposal", p.id(), null,
                                Map.of("type", p.type(), "auto", true, "note", guard));
                        return new Outcome(null, guard);
                    }
                    createdId = applyPriceList(p, venue, source, draft, after);
                }
                case "EVENT" -> createdId = applyEvent(p, venue, parse(content, EventDraft.class), after);
                case "OPENING_HOURS" -> {
                    List<HourRange> week = parse(content, OpeningHoursDraft.class).hours();
                    after.put("before", writer.publishHours(venue.id(), week));
                    after.put("hours", week);
                }
                case "ADDRESS" -> applyAddress(venue, parse(content, AddressDraft.class), after);
                case "MERGE" -> applyMerge(venue, parse(p.content(), MergeDraft.class), after);
                default -> throw ApiException.badRequest("PROPOSAL_TYPE_UNSUPPORTED",
                        "Chưa hỗ trợ duyệt loại đề xuất " + p.type());
            }
            repo.markReviewed(p.id(), "APPROVED", actorId, null, now);
            if (edited) {
                after.put("content", content);
            }
            audit.record(actorId, "PROPOSAL_APPROVED", "proposal", p.id(), null, after);
            return new Outcome(new ReviewResult(p.id(), "APPROVED", createdId), null);
        });
        if (outcome.autoRejected() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "PROPOSAL_AUTO_REJECTED", outcome.autoRejected());
        }
        return outcome.result();
    }

    /**
     * Bulk approval: approves the proposal as is when nothing needs a human look. Otherwise it stays pending and
     * PROPOSAL_NEEDS_REVIEW says why (merge, stale, 30-day rule, price problems, warnings, uncertain address).
     */
    public ReviewResult approveIfClean(long actorId, long id) {
        return approvePreviewed(actorId, id, null, null);
    }

    public ReviewResult approvePreviewed(long actorId, long id, String type, String fingerprint) {
        return tx.execute(s -> {
            ProposalRecord p = lockOpen(id);
            repo.venue(p.venueId(), true).orElseThrow(ProposalService::notFound);
            ProposalDetail d = detail(id);
            if ((type != null && !type.equals(d.type())) || (fingerprint != null
                    && !fingerprint.equals(fingerprint(d, d.venue().dataVersion())))) {
                throw ApiException.conflict("PREVIEW_CHANGED", "Đề xuất hoặc quán đã thay đổi, hãy xem lại trước khi duyệt");
            }
            return approveClean(actorId, id, d);
        });
    }

    private ReviewResult approveClean(long actorId, long id, ProposalDetail d) {
        if (!"PENDING".equals(d.status())) {
            throw ApiException.conflict("PROPOSAL_ALREADY_REVIEWED", "AWAITING_OWNER".equals(d.status())
                    ? "Đang chờ chủ quán xác nhận" : "Đề xuất này đã được xử lý");
        }
        String reason = needsReview(d);
        if (reason != null) {
            throw ApiException.conflict("PROPOSAL_NEEDS_REVIEW", reason);
        }
        return approve(actorId, id, new ApproveRequest(d.venue().dataVersion(), null));
    }

    /** Why a proposal should be reviewed one by one, or null. */
    static String needsReview(ProposalDetail d) {
        if ("MERGE".equals(d.type())) {
            return "Gộp quán khó hoàn tác, cần xem từng cặp";
        }
        if ("MERGED".equals(d.venue().status())) {
            return "Quán đã được gộp vào quán khác";
        }
        // an event is only added, so a venue changed in the meantime has nothing it could overwrite
        if (d.stale() && !"EVENT".equals(d.type())) {
            return "Dữ liệu quán đã đổi sau khi tạo đề xuất";
        }
        if (d.guard() != null) {
            return d.guard();
        }
        if (!d.problems().isEmpty()) {
            return ("OPENING_HOURS".equals(d.type()) ? "Giờ mở cửa có lỗi: " : "Bảng giá có lỗi: ")
                    + d.problems().get(0);
        }
        JsonNode warnings = d.content().path("warnings");
        if (warnings.isArray() && !warnings.isEmpty()) {
            return "Có cảnh báo: " + warnings.get(0).asString();
        }
        if ("ADDRESS".equals(d.type())) {
            JsonNode c = d.content();
            if (c.path("approximate").asBoolean(false)) {
                return "Vị trí gần đúng (không tìm thấy số nhà)";
            }
            String declared = d.venue().ward();
            if (!c.path("wardMatched").asBoolean(false) && declared != null && !declared.isBlank()) {
                return "Vị trí khác phường đã khai (" + declared + ")";
            }
            if (c.path("movedMeters").asDouble(-1) > GeocodeVenueHandler.FAR_MOVE_METERS) {
                return "Vị trí dịch xa " + Math.round(c.path("movedMeters").asDouble()) + " m so với hiện tại";
            }
        }
        return null;
    }

    private static String fingerprint(ProposalDetail d, int version) {
        return Hashes.sha256(String.valueOf(d.id()), d.type(), String.valueOf(d.venue().id()),
                String.valueOf(version), String.valueOf(d.baseVersion()), String.valueOf(d.confidence()),
                String.valueOf(d.source()), d.content().toString());
    }

    public ApproveAllPreview previewApproval(String type, int limit) {
        Map<Long, Integer> changes = new HashMap<>();
        List<ApprovalItem> items = new ArrayList<>();
        int low = 0;
        int held = 0;
        boolean more = false;
        for (var candidate : repo.pendingCandidates(type)) {
            if (candidate.held()) {
                held++;
                continue;
            }
            ProposalDetail d;
            try {
                d = detail(candidate.id());
            } catch (ApiException e) {
                held++;
                continue;
            }
            int prior = changes.getOrDefault(d.venue().id(), 0);
            if (!"PENDING".equals(d.status()) || (prior > 0 && !"EVENT".equals(d.type())) || needsReview(d) != null) {
                held++;
                continue;
            }
            if (items.size() == limit) {
                more = true;
                break;
            }
            // Each preceding approval of this venue bumps its version once.
            items.add(new ApprovalItem(d.id(), fingerprint(d, d.venue().dataVersion() + prior)));
            changes.put(d.venue().id(), prior + 1);
            if (d.confidence() == null || d.confidence() < LOW_CONFIDENCE) {
                low++;
            }
        }
        return new ApproveAllPreview(items.size(), low, held, LOW_CONFIDENCE, items, more);
    }

    /** Venue name of a proposal, for bulk reports. */
    public String label(long id) {
        return repo.find(id, false).flatMap(p -> repo.venue(p.venueId(), false)).map(VenueBrief::name).orElse(null);
    }

    public ReviewResult reject(long actorId, long id, String note) {
        return tx.execute(s -> {
            ProposalRecord p = lockOpen(id);
            repo.markReviewed(p.id(), "REJECTED", actorId, note.strip(), OffsetDateTime.now(clock));
            audit.record(actorId, "PROPOSAL_REJECTED", "proposal", p.id(), null,
                    Map.of("type", p.type(), "note", note.strip()));
            return new ReviewResult(p.id(), "REJECTED", null);
        });
    }

    // ------------------------------------------------------------------ apply

    private long applyPriceList(ProposalRecord p, VenueBrief venue, SourceBrief source, PriceDraft draft,
            Map<String, Object> after) {
        LocalDate confirmed = source != null && source.postedAt() != null
                ? source.postedAt().atZoneSameInstant(clock.getZone()).toLocalDate()
                : LocalDate.now(clock);
        PublishedPrice published = writer.publishPriceList(venue.id(), p.sourceId(), "AI", draft, confirmed);
        after.put("priceListId", published.priceListId());
        after.put("supersededPriceListId", published.supersededId());
        after.put("rules", published.rules());
        after.put("confirmedAt", confirmed);
        return published.priceListId();
    }

    private long applyEvent(ProposalRecord p, VenueBrief venue, EventDraft e, Map<String, Object> after) {
        long eventId = writer.publishEvent(venue.id(), p.sourceId(), e);
        after.put("eventId", eventId);
        return eventId;
    }

    private void applyAddress(VenueBrief venue, AddressDraft a, Map<String, Object> after) {
        if (a.address() == null || a.address().isBlank() || a.lat() == null || a.lng() == null) {
            throw ApiException.badRequest("ADDRESS_INVALID", "Cần địa chỉ và tọa độ");
        }
        if (!GeoMath.inHanoi(a.lat(), a.lng())) {
            throw ApiException.badRequest("ADDRESS_INVALID", "Tọa độ nằm ngoài Hà Nội");
        }
        repo.updateAddress(venue.id(), a.address().strip(), a.lat(), a.lng());
        after.put("before", Map.of("address", String.valueOf(venue.address()), "lat", String.valueOf(venue.lat()),
                "lng", String.valueOf(venue.lng())));
        after.put("address", a.address().strip());
        after.put("lat", a.lat());
        after.put("lng", a.lng());
    }

    private void applyMerge(VenueBrief keep, MergeDraft m, Map<String, Object> after) {
        if (m.keepId() == null || m.mergeId() == null || m.keepId() != keep.id()) {
            throw ApiException.badRequest("MERGE_INVALID", "Đề xuất gộp không hợp lệ");
        }
        VenueBrief merge = repo.venue(m.mergeId(), true).orElseThrow(ProposalService::notFound);
        if ("MERGED".equals(merge.status())) {
            throw ApiException.conflict("VENUE_MERGED", "Quán \"" + merge.name() + "\" đã được gộp trước đó");
        }
        if (repo.venueHasOwner(merge.id())) {
            throw ApiException.conflict("MERGE_HAS_OWNER",
                    "Quán \"" + merge.name() + "\" đã có chủ nhận; cần xử lý thủ công trước khi gộp");
        }
        repo.mergeInto(merge.id(), keep.id());
        repo.bumpVenue(keep.id());
        after.put("keepId", keep.id());
        after.put("mergeId", merge.id());
    }

    // ------------------------------------------------------------------ 30-day rule

    /** Rejection reason under the 30-day rule, or null if overwriting is allowed. */
    private String ownerGuard(Optional<ActivePrice> current, SourceBrief source) {
        if (current.isEmpty() || !OWNER_ORIGINS.contains(current.get().origin())) {
            return null;
        }
        if (source != null && "OWNER_SUBMIT".equals(source.channel())) {
            return null;    // the owner's own post, moved to the admin queue after 7 days
        }
        LocalDate confirmed = current.get().confirmedAt();
        LocalDate today = LocalDate.now(clock);
        if (confirmed.isBefore(today.minusDays(OWNER_PROTECTION_DAYS))) {
            return null;
        }
        if (source == null || !source.officialFanpage()) {
            return "Chủ quán đã cập nhật bảng giá ngày " + confirmed.format(DATE) + " (trong vòng "
                    + OWNER_PROTECTION_DAYS + " ngày); đề xuất từ nguồn không phải fanpage chính thức của quán "
                    + "không được ghi đè dữ liệu của chủ quán.";
        }
        LocalDate posted = source.postedAt() == null ? null
                : source.postedAt().atZoneSameInstant(clock.getZone()).toLocalDate();
        if (posted == null || !posted.isAfter(confirmed)) {
            return "Bài trên fanpage chính thức đăng " + (posted == null ? "không rõ ngày" : "ngày " + posted.format(DATE))
                    + ", không mới hơn lần chủ quán cập nhật bảng giá ngày " + confirmed.format(DATE)
                    + "; giữ dữ liệu của chủ quán.";
        }
        return null;
    }

    // ------------------------------------------------------------------ helpers

    private ProposalRecord lockOpen(long id) {
        ProposalRecord p = repo.find(id, true).orElseThrow(ProposalService::notFound);
        if (!p.open()) {
            throw ApiException.conflict("PROPOSAL_ALREADY_REVIEWED", "Đề xuất này đã được xử lý");
        }
        return p;
    }

    private SourceBrief source(ProposalRecord p, VenueBrief venue) {
        if (p.sourceId() == null) {
            return null;
        }
        return repo.source(p.sourceId())
                .map(s -> new SourceBrief(s.id(), s.kind(), s.channel(), s.url(), s.contentText(), s.postedAt(),
                        s.collectedAt(), s.hasFile(), OfficialPage.isOfficial(s.channel(), s.url(), venue.fanpageUrl())))
                .orElse(null);
    }

    private <T> T parse(JsonNode node, Class<T> type) {
        try {
            return json.treeToValue(node, type);
        } catch (JacksonException e) {
            throw ApiException.badRequest("PROPOSAL_CONTENT_INVALID", "Nội dung đề xuất không đúng định dạng");
        }
    }

    private static ApiException notFound() {
        return ApiException.notFound("PROPOSAL_NOT_FOUND", "Không tìm thấy đề xuất");
    }
}
