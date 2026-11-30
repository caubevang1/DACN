package vn.musicbox.review.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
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
import vn.musicbox.ingestion.geo.GeoMath;
import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.pricing.dto.PriceDraft.RuleDraft;
import vn.musicbox.pricing.repository.PriceReadRepository;
import vn.musicbox.pricing.repository.PriceReadRepository.ActivePrice;
import vn.musicbox.pricing.service.PriceRuleChecker;
import vn.musicbox.pricing.service.PriceRuleChecker.Checked;
import vn.musicbox.review.dto.ProposalDtos.ApproveRequest;
import vn.musicbox.review.dto.ProposalDtos.ProposalDetail;
import vn.musicbox.review.dto.ProposalDtos.ProposalPage;
import vn.musicbox.review.dto.ProposalDtos.ReviewResult;
import vn.musicbox.review.dto.ProposalDtos.SourceBrief;
import vn.musicbox.review.dto.ProposalDtos.VenueBrief;
import vn.musicbox.review.repository.ProposalRepository;
import vn.musicbox.review.repository.ProposalRepository.ProposalRecord;
import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.shared.exception.ApiException;

/**
 * Duyệt đề xuất: mỗi lần duyệt là một transaction (khóa đề xuất và quán, kiểm tra phiên bản dữ liệu quán,
 * ghi dữ liệu chính thức, tăng {@code data_version}, ghi audit_log).
 * Quy tắc 30 ngày: bảng giá chủ quán đăng hoặc xác nhận trong 30 ngày không bị đề xuất từ nguồn khác ghi đè,
 * trừ bài mới hơn trên fanpage chính thức của quán; vi phạm thì đề xuất bị từ chối kèm lý do.
 */
@Service
public class ProposalService {

    public static final int OWNER_PROTECTION_DAYS = 30;
    private static final Set<String> OWNER_ORIGINS = Set.of("OWNER", "OWNER_CONFIRMED");
    private static final Set<String> EVENT_TYPES = Set.of("PROMOTION", "TEMP_CLOSED", "HOURS_CHANGE", "OPENING", "OTHER");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ProposalRepository repo;
    private final PriceReadRepository prices;
    private final AuditService audit;
    private final JsonMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;

    public ProposalService(ProposalRepository repo, PriceReadRepository prices, AuditService audit, JsonMapper json,
            TransactionTemplate tx, Clock clock) {
        this.repo = repo;
        this.prices = prices;
        this.audit = audit;
        this.json = json;
        this.tx = tx;
        this.clock = clock;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record EventDraft(String type, String title, String conditions, LocalDate startDate, LocalDate endDate,
            Boolean endGuessed) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AddressDraft(String address, Double lat, Double lng) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MergeDraft(Long keepId, Long mergeId) {
    }

    public ProposalPage list(String status, String type, int page, int size) {
        return repo.page(status, type, page, size);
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
                    current = prices.activePrice(venue.id()).<JsonNode>map(a -> json.valueToTree(a.draft()))
                            .orElse(NullNode.getInstance());
                    problems = PriceRuleChecker.check(parse(p.content(), PriceDraft.class),
                            prices.roomTypes(venue.id())).problems();
                    guard = p.open() ? ownerGuard(venue, source) : null;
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
                    p.baseVersion(), p.createdAt(), p.reviewNote(), p.reviewerEmail(), p.reviewedAt(), venue, source,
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
                    String guard = ownerGuard(venue, source);
                    if (guard != null) {
                        repo.markReviewed(p.id(), "REJECTED", actorId, guard, now);
                        audit.record(actorId, "PROPOSAL_REJECTED", "proposal", p.id(), null,
                                Map.of("type", p.type(), "auto", true, "note", guard));
                        return new Outcome(null, guard);
                    }
                    createdId = applyPriceList(p, venue, source, parse(content, PriceDraft.class), after);
                }
                case "EVENT" -> createdId = applyEvent(p, venue, parse(content, EventDraft.class), after);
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

    public ReviewResult reject(long actorId, long id, String note) {
        return tx.execute(s -> {
            ProposalRecord p = lockOpen(id);
            repo.markReviewed(p.id(), "REJECTED", actorId, note.strip(), OffsetDateTime.now(clock));
            audit.record(actorId, "PROPOSAL_REJECTED", "proposal", p.id(), null,
                    Map.of("type", p.type(), "note", note.strip()));
            return new ReviewResult(p.id(), "REJECTED", null);
        });
    }

    // ------------------------------------------------------------------ áp dụng

    private long applyPriceList(ProposalRecord p, VenueBrief venue, SourceBrief source, PriceDraft draft,
            Map<String, Object> after) {
        Checked checked = PriceRuleChecker.check(draft, prices.roomTypes(venue.id()));
        if (!checked.ok()) {
            throw ApiException.badRequest("PRICE_DRAFT_INVALID", "Bảng giá còn lỗi, sửa trước khi duyệt")
                    .withProperty("problems", checked.problems());
        }
        PriceDraft d = checked.draft();
        Map<String, Long> typeIds = repo.upsertRoomTypes(venue.id(), d.roomTypes());
        Optional<Long> old = repo.supersedeActive(venue.id());
        LocalDate confirmed = source != null && source.postedAt() != null
                ? source.postedAt().atZoneSameInstant(clock.getZone()).toLocalDate()
                : LocalDate.now(clock);
        LocalDate effective = d.effectiveFrom() != null ? d.effectiveFrom() : confirmed;
        long listId = repo.insertPriceList(venue.id(), p.sourceId(), "AI", effective, confirmed);
        for (RuleDraft r : d.rules()) {
            repo.insertRule(listId, typeIds.get(PriceRuleChecker.key(r.roomType())), r.days(),
                    PriceRuleChecker.parseTime(r.start()), PriceRuleChecker.parseTime(r.end()), r.pricePerHour(),
                    Boolean.TRUE.equals(r.unitGuessed()));
        }
        repo.bumpVenue(venue.id());
        after.put("priceListId", listId);
        after.put("supersededPriceListId", old.orElse(null));
        after.put("rules", d.rules().size());
        after.put("confirmedAt", confirmed);
        return listId;
    }

    private long applyEvent(ProposalRecord p, VenueBrief venue, EventDraft e, Map<String, Object> after) {
        String type = e.type() == null ? "" : e.type().trim().toUpperCase();
        if (!EVENT_TYPES.contains(type)) {
            throw ApiException.badRequest("EVENT_INVALID", "Loại sự kiện không hợp lệ");
        }
        if (e.title() == null || e.title().isBlank() || e.title().length() > 300) {
            throw ApiException.badRequest("EVENT_INVALID", "Sự kiện cần tiêu đề (tối đa 300 ký tự)");
        }
        if (e.startDate() == null || e.endDate() == null || e.endDate().isBefore(e.startDate())) {
            throw ApiException.badRequest("EVENT_INVALID", "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu");
        }
        String conditions = e.conditions() == null || e.conditions().isBlank() ? null : e.conditions().strip();
        long eventId = repo.insertEvent(venue.id(), p.sourceId(), type, e.title().strip(), conditions, e.startDate(),
                e.endDate(), Boolean.TRUE.equals(e.endGuessed()));
        repo.bumpVenue(venue.id());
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

    // ------------------------------------------------------------------ quy tắc 30 ngày

    /** Lý do từ chối theo quy tắc 30 ngày, hoặc null nếu được ghi đè. */
    private String ownerGuard(VenueBrief venue, SourceBrief source) {
        Optional<ActivePrice> current = prices.activePrice(venue.id());
        if (current.isEmpty() || !OWNER_ORIGINS.contains(current.get().origin())) {
            return null;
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

    // ------------------------------------------------------------------ tiện ích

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
                        s.collectedAt(), s.hasFile(), OfficialPage.matches(s.url(), venue.fanpageUrl())))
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
