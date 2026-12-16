package vn.musicbox.owner.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vn.musicbox.venue.dto.HourRange;
import vn.musicbox.venue.dto.OpeningHoursDraft;
import vn.musicbox.venue.repository.OpeningHoursRepository;
import vn.musicbox.venue.service.OpeningHoursRules;
import vn.musicbox.owner.dto.OwnerDtos.AwaitingRow;
import vn.musicbox.owner.dto.OwnerDtos.ConfirmDetail;
import vn.musicbox.owner.dto.OwnerDtos.ConfirmRequest;
import vn.musicbox.owner.dto.OwnerDtos.ConfirmResult;
import vn.musicbox.owner.repository.OwnerVenueRepository;
import vn.musicbox.owner.worker.OwnerFollowUpHandler;
import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.pricing.repository.PriceReadRepository;
import vn.musicbox.pricing.repository.PriceReadRepository.ActivePrice;
import vn.musicbox.pricing.service.PriceDiff;
import vn.musicbox.pricing.service.PriceDiff.Decision;
import vn.musicbox.pricing.service.PriceDiff.Line;
import vn.musicbox.review.dto.ProposalDtos.SourceBrief;
import vn.musicbox.review.dto.ProposalDtos.VenueBrief;
import vn.musicbox.review.repository.ProposalRepository;
import vn.musicbox.review.repository.ProposalRepository.ProposalRecord;
import vn.musicbox.review.service.OfficialPage;
import vn.musicbox.review.service.OfficialWriter;
import vn.musicbox.review.service.OfficialWriter.EventDraft;
import vn.musicbox.review.service.OfficialWriter.PublishedPrice;
import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.shared.exception.ApiException;

/**
 * The owner confirms changes extracted from their own post (report 3.5.5). The comparison with current data
 * is recomputed on every read and again before writing, so changes made meanwhile are never overwritten.
 * Accepted lines are published with origin OWNER_CONFIRMED and a link to the post.
 */
@Service
public class OwnerConfirmService {

    private final ProposalRepository proposals;
    private final OwnerVenueRepository venues;
    private final PriceReadRepository prices;
    private final OfficialWriter writer;
    private final OpeningHoursRepository hours;
    private final AuditService audit;
    private final JsonMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;

    public OwnerConfirmService(ProposalRepository proposals, OwnerVenueRepository venues, PriceReadRepository prices,
            OfficialWriter writer, OpeningHoursRepository hours, AuditService audit, JsonMapper json,
            TransactionTemplate tx, Clock clock) {
        this.hours = hours;
        this.proposals = proposals;
        this.venues = venues;
        this.prices = prices;
        this.writer = writer;
        this.audit = audit;
        this.json = json;
        this.tx = tx;
        this.clock = clock;
    }

    public List<AwaitingRow> awaiting(long venueId) {
        return venues.awaiting(venueId, OwnerFollowUpHandler.ESCALATE_AFTER);
    }

    public ConfirmDetail detail(long venueId, long id) {
        return tx.execute(s -> {
            ProposalRecord p = find(venueId, id, false);
            VenueBrief venue = proposals.venue(venueId, false).orElseThrow(OwnerConfirmService::notFound);
            SourceBrief source = source(p, venue);
            boolean stale = p.baseVersion() != null && p.baseVersion() != venue.dataVersion();
            OffsetDateTime escalates = p.createdAt().plus(OwnerFollowUpHandler.ESCALATE_AFTER);
            if ("PRICE_LIST".equals(p.type())) {
                PriceDraft proposed = parse(p.content(), PriceDraft.class);
                PriceDraft current = prices.priceForChange(venueId, proposed.effectiveFrom())
                        .map(ActivePrice::draft).orElse(null);
                return new ConfirmDetail(p.id(), p.type(), p.status(), venueId, venue.name(), venue.dataVersion(), stale,
                        p.createdAt(), escalates, source, PriceDiff.lines(current, proposed), current, proposed, null,
                        null, null, writer.problems(venueId, proposed));
            }
            if ("OPENING_HOURS".equals(p.type())) {
                List<HourRange> proposed = parse(p.content(), OpeningHoursDraft.class).hours();
                return new ConfirmDetail(p.id(), p.type(), p.status(), venueId, venue.name(), venue.dataVersion(), stale,
                        p.createdAt(), escalates, source, List.of(), null, null, null, hours.list(venueId), proposed,
                        OpeningHoursRules.problems(proposed == null ? List.of() : proposed));
            }
            return new ConfirmDetail(p.id(), p.type(), p.status(), venueId, venue.name(), venue.dataVersion(), stale,
                    p.createdAt(), escalates, source, List.of(), null, null, p.content(), null, null, List.of());
        });
    }

    public ConfirmResult confirm(long ownerId, long venueId, long id, ConfirmRequest req) {
        return tx.execute(s -> {
            ProposalRecord p = find(venueId, id, true);
            requireAwaiting(p);
            VenueBrief venue = proposals.venue(venueId, true).orElseThrow(OwnerConfirmService::notFound);
            if (req.venueVersion() != venue.dataVersion()) {
                throw ApiException.conflict("VENUE_VERSION_CONFLICT",
                        "Dữ liệu quán vừa thay đổi; hệ thống đã so sánh lại, hãy xem lại các dòng rồi xác nhận");
            }
            OffsetDateTime now = OffsetDateTime.now(clock);
            LocalDate today = LocalDate.now(clock);
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("type", p.type());
            after.put("venueId", venueId);
            int accepted;
            int total;

            if ("PRICE_LIST".equals(p.type())) {
                PriceDraft proposed = parse(p.content(), PriceDraft.class);
                PriceDraft current = prices.priceForChange(venueId, proposed.effectiveFrom())
                        .map(ActivePrice::draft).orElse(null);
                List<Line> lines = PriceDiff.lines(current, proposed);
                Map<String, Decision> decisions = new LinkedHashMap<>();
                if (req.decisions() != null) {
                    req.decisions().forEach(d -> decisions.put(d.key(), d));
                }
                PriceDraft result;
                try {
                    result = PriceDiff.apply(current, proposed, decisions);
                } catch (IllegalArgumentException e) {
                    throw ApiException.conflict("PROPOSAL_LINES_CHANGED",
                            "Danh sách thay đổi đã khác lúc bạn mở trang; hãy tải lại rồi xác nhận");
                }
                total = lines.size();
                accepted = (int) decisions.values().stream().filter(d -> d.action() == PriceDiff.Action.ACCEPT).count();
                after.put("decisions", decisions.values());
                if (accepted > 0) {
                    PublishedPrice published = writer.publishPriceList(venueId, p.sourceId(), "OWNER_CONFIRMED", result,
                            today);
                    after.put("priceListId", published.priceListId());
                    after.put("supersededPriceListId", published.supersededId());
                }
            } else if ("EVENT".equals(p.type())) {
                EventDraft event = req.event() != null ? req.event() : parse(p.content(), EventDraft.class);
                after.put("eventId", writer.publishEvent(venueId, p.sourceId(), event));
                after.put("event", event);
                accepted = 1;
                total = 1;
            } else if ("OPENING_HOURS".equals(p.type())) {
                List<HourRange> week = parse(p.content(), OpeningHoursDraft.class).hours();
                after.put("before", writer.publishHours(venueId, week));
                after.put("hours", week);
                accepted = 1;
                total = 1;
            } else {
                throw ApiException.badRequest("PROPOSAL_TYPE_UNSUPPORTED", "Loại đề xuất này do quản trị viên duyệt");
            }

            String status = accepted > 0 ? "APPROVED" : "REJECTED";
            String note = accepted > 0 ? "Chủ quán chấp nhận " + accepted + "/" + total + " thay đổi"
                    : total == 0 ? "Không còn thay đổi so với dữ liệu hiện tại" : "Chủ quán bỏ tất cả thay đổi";
            proposals.markReviewed(p.id(), status, ownerId, note, now);
            audit.record(ownerId, accepted > 0 ? "PROPOSAL_CONFIRMED" : "PROPOSAL_DISMISSED", "proposal", p.id(), null,
                    after);
            return new ConfirmResult(p.id(), status, accepted, total);
        });
    }

    public ConfirmResult dismiss(long ownerId, long venueId, long id) {
        return tx.execute(s -> {
            ProposalRecord p = find(venueId, id, true);
            requireAwaiting(p);
            proposals.markReviewed(p.id(), "REJECTED", ownerId, "Chủ quán bỏ qua", OffsetDateTime.now(clock));
            audit.record(ownerId, "PROPOSAL_DISMISSED", "proposal", p.id(), null, Map.of("type", p.type()));
            return new ConfirmResult(p.id(), "REJECTED", 0, 0);
        });
    }

    private ProposalRecord find(long venueId, long id, boolean lock) {
        ProposalRecord p = proposals.find(id, lock).orElseThrow(OwnerConfirmService::notFound);
        if (p.venueId() != venueId) {
            throw notFound();
        }
        return p;
    }

    private static void requireAwaiting(ProposalRecord p) {
        if ("PENDING".equals(p.status())) {
            throw ApiException.conflict("PROPOSAL_ESCALATED",
                    "Đã quá 7 ngày nên thay đổi này đã chuyển cho quản trị viên duyệt");
        }
        if (!"AWAITING_OWNER".equals(p.status())) {
            throw ApiException.conflict("PROPOSAL_ALREADY_REVIEWED", "Thay đổi này đã được xử lý");
        }
    }

    private SourceBrief source(ProposalRecord p, VenueBrief venue) {
        if (p.sourceId() == null) {
            return null;
        }
        return proposals.source(p.sourceId())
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
        return ApiException.notFound("PROPOSAL_NOT_FOUND", "Không tìm thấy thay đổi cần xác nhận");
    }
}
