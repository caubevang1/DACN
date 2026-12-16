package vn.musicbox.review.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.pricing.dto.PriceDraft.RuleDraft;
import vn.musicbox.pricing.repository.PriceReadRepository;
import vn.musicbox.pricing.service.PriceRuleChecker;
import vn.musicbox.pricing.service.PriceRuleChecker.Checked;
import vn.musicbox.review.repository.ProposalRepository;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.venue.dto.HourRange;
import vn.musicbox.venue.repository.OpeningHoursRepository;
import vn.musicbox.venue.service.OpeningHoursRules;

/**
 * Writes official prices, opening hours and events; shared by admin review, owner confirmation and the owner portal.
 * Callers hold the venue lock and run inside a transaction. Every write bumps {@code data_version}.
 */
@Component
public class OfficialWriter {

    public static final Set<String> EVENT_TYPES = Set.of("PROMOTION", "TEMP_CLOSED", "HOURS_CHANGE", "OPENING", "OTHER");

    private final Clock clock;
    private final ProposalRepository repo;
    private final PriceReadRepository prices;
    private final OpeningHoursRepository hours;

    public OfficialWriter(Clock clock, ProposalRepository repo, PriceReadRepository prices, OpeningHoursRepository hours) {
        this.clock = clock;
        this.repo = repo;
        this.prices = prices;
        this.hours = hours;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EventDraft(String type, String title, String conditions, LocalDate startDate, LocalDate endDate,
            Boolean endGuessed) {
    }

    public record PublishedPrice(long priceListId, Long supersededId, int rules) {
    }

    /** Checks the draft, then replaces the active list. {@code origin}: AI, ADMIN, OWNER, OWNER_CONFIRMED. */
    public PublishedPrice publishPriceList(long venueId, Long sourceId, String origin, PriceDraft draft,
            LocalDate confirmedAt) {
        Checked checked = PriceRuleChecker.check(draft, prices.roomTypes(venueId));
        if (!checked.ok()) {
            throw ApiException.badRequest("PRICE_DRAFT_INVALID", "Bảng giá còn lỗi, sửa trước khi lưu")
                    .withProperty("problems", checked.problems());
        }
        PriceDraft d = checked.draft();
        Map<String, Long> typeIds = repo.upsertRoomTypes(venueId, d.roomTypes());
        LocalDate today = LocalDate.now(clock);
        LocalDate effective = d.effectiveFrom() != null ? d.effectiveFrom() : confirmedAt;
        boolean scheduled = effective.isAfter(today);
        Optional<Long> old = repo.retirePrices(venueId, today, scheduled ? effective : null);
        long listId = repo.insertPriceList(venueId, sourceId, origin, effective, confirmedAt, scheduled);
        for (RuleDraft r : d.rules()) {
            repo.insertRule(listId, typeIds.get(PriceRuleChecker.key(r.roomType())), r.days(),
                    PriceRuleChecker.parseTime(r.start()), PriceRuleChecker.parseTime(r.end()), r.pricePerHour(),
                    Boolean.TRUE.equals(r.unitGuessed()));
        }
        repo.bumpVenue(venueId);
        return new PublishedPrice(listId, old.orElse(null), d.rules().size());
    }

    /** Checks the week, then replaces the venue's opening hours. Returns the hours it replaced. */
    public List<HourRange> publishHours(long venueId, List<HourRange> week) {
        List<String> problems = OpeningHoursRules.problems(week == null ? List.of() : week);
        if (week == null || week.isEmpty() || !problems.isEmpty()) {
            throw ApiException.badRequest("OPENING_HOURS_INVALID",
                    problems.isEmpty() ? "Lịch mở cửa trống" : problems.getFirst()).withProperty("problems", problems);
        }
        List<HourRange> before = hours.list(venueId);
        hours.replace(venueId, OpeningHoursRules.sorted(week));
        repo.bumpVenue(venueId);
        return before;
    }

    public long publishEvent(long venueId, Long sourceId, EventDraft e) {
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
        long eventId = repo.insertEvent(venueId, sourceId, type, e.title().strip(), conditions, e.startDate(),
                e.endDate(), Boolean.TRUE.equals(e.endGuessed()));
        repo.bumpVenue(venueId);
        return eventId;
    }

    /** Problems of a draft without writing (for previews). */
    public List<String> problems(long venueId, PriceDraft draft) {
        return PriceRuleChecker.check(draft, prices.roomTypes(venueId)).problems();
    }
}
