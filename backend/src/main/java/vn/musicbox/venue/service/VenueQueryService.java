package vn.musicbox.venue.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.venue.dto.VenueDtos.ChainDetail;
import vn.musicbox.venue.dto.VenueDtos.MergedVenue;
import vn.musicbox.venue.dto.VenueDtos.PriceGroup;
import vn.musicbox.venue.dto.VenueDtos.PriceListView;
import vn.musicbox.venue.dto.VenueDtos.PriceRuleView;
import vn.musicbox.venue.dto.VenueDtos.RoomTypeView;
import vn.musicbox.venue.dto.VenueDtos.VenueDetail;
import vn.musicbox.venue.dto.VenueDtos.VenuePage;
import vn.musicbox.venue.dto.VenueDtos.WardCount;
import vn.musicbox.venue.dto.VenueSearchParams;
import vn.musicbox.venue.repository.VenueDetailRepository;
import vn.musicbox.venue.repository.VenueDetailRepository.ChainRow;
import vn.musicbox.venue.repository.VenueDetailRepository.PriceListRow;
import vn.musicbox.venue.repository.VenueDetailRepository.VenueRow;
import vn.musicbox.venue.repository.VenueSearchRepository;
import vn.musicbox.venue.repository.VenueSearchRepository.Bounds;
import vn.musicbox.venue.repository.VenueSearchRepository.Criteria;

/** Read-only venue lookups for users: list, detail, chains. */
@Service
@Transactional(readOnly = true)
public class VenueQueryService {

    /** Price lists confirmed longer ago than this show a "may have changed" label. */
    public static final int STALE_AFTER_DAYS = 90;

    /** Every matching venue by name, up to 200. */
    private static final VenueSearchParams ALL_BY_NAME = new VenueSearchParams(null, null, null, null, null, null,
            null, null, null, null, null, null, null, null, null, null, null, null, null, null, "name", 0, 200);

    private final VenueSearchRepository search;
    private final VenueDetailRepository detail;
    private final Clock clock;

    public VenueQueryService(VenueSearchRepository search, VenueDetailRepository detail, Clock clock) {
        this.search = search;
        this.detail = detail;
        this.clock = clock;
    }

    public VenuePage search(VenueSearchParams p) {
        return search.search(criteria(p, chainId(p), null), LocalDateTime.now(clock));
    }

    /** The same search among the active venues the user saved. */
    public VenuePage saved(long userId, VenueSearchParams p) {
        return search.search(criteria(p, chainId(p), userId), LocalDateTime.now(clock));
    }

    public List<WardCount> wards() {
        return search.wards();
    }

    /** Venue detail by slug; {@link MergedVenue} if merged. HIDDEN venues are treated as missing. */
    public Object bySlug(String slug) {
        LocalDateTime now = LocalDateTime.now(clock);
        VenueRow v = detail.findBySlug(slug, now)
                .filter(row -> !"HIDDEN".equals(row.status()))
                .orElseThrow(() -> ApiException.notFound("VENUE_NOT_FOUND", "Không tìm thấy quán"));
        if ("MERGED".equals(v.status())) {
            return new MergedVenue("MERGED", v.mergedIntoSlug());
        }
        List<RoomTypeView> roomTypes = detail.roomTypes(v.id());
        PriceListView priceList = detail.activePriceList(v.id(), now.toLocalDate())
                .map(pl -> priceList(pl, roomTypes, now.toLocalDate()))
                .orElse(null);
        return new VenueDetail(v.id(), v.slug(), v.name(), v.status(), v.address(), v.ward(), v.lat(), v.lng(),
                v.phone(), v.chain(), v.fanpageUrl(), v.minBookingMinutes(),
                "ACTIVE".equals(v.status()) && v.openNow(),
                detail.openingHours(v.id()), roomTypes, priceList, detail.events(v.id(), now.toLocalDate()),
                v.hasOwner(), v.onlineBooking(), v.avatarUrl());
    }

    public ChainDetail chain(String slug) {
        ChainRow chain = detail.chainBySlug(slug)
                .orElseThrow(() -> ApiException.notFound("CHAIN_NOT_FOUND", "Không tìm thấy chuỗi quán"));
        VenuePage venues = search.search(criteria(ALL_BY_NAME, chain.id(), null), LocalDateTime.now(clock));
        return new ChainDetail(chain.slug(), chain.name(), venues.items(), chain.closedVenues(), chain.fanpageUrl(),
                chain.latestClose());
    }

    private PriceListView priceList(PriceListRow pl, List<RoomTypeView> roomTypes, LocalDate today) {
        Map<Long, List<PriceRuleView>> rulesByType = new LinkedHashMap<>();
        for (var r : detail.priceRules(pl.id())) {
            rulesByType.computeIfAbsent(r.roomTypeId(), k -> new java.util.ArrayList<>())
                    .add(new PriceRuleView(r.days(), r.start(), r.end(), r.pricePerHour(), r.unitGuessed()));
        }
        List<PriceGroup> groups = roomTypes.stream()
                .filter(rt -> rulesByType.containsKey(rt.id()))
                .map(rt -> new PriceGroup(rt.id(), rt.name(), rt.minCapacity(), rt.maxCapacity(),
                        rulesByType.get(rt.id())))
                .toList();
        boolean stale = pl.confirmedAt().isBefore(today.minusDays(STALE_AFTER_DAYS));
        return new PriceListView(pl.id(), pl.origin(), pl.effectiveFrom(), pl.confirmedAt(), stale, pl.source(),
                groups);
    }

    private Long chainId(VenueSearchParams p) {
        if (p.chain() == null || p.chain().isBlank()) {
            return null;
        }
        return detail.chainBySlug(p.chain().trim()).map(ChainRow::id).orElse(-1L);   // unknown chain: no rows
    }

    private Criteria criteria(VenueSearchParams p, Long chainId, Long savedBy) {
        LocalDateTime from = null;
        LocalDateTime to = null;
        if (p.hasTimeWindow()) {
            LocalDate day = p.date() != null ? p.date() : LocalDate.now(clock);
            from = day.atTime(p.from());
            to = day.atTime(p.to());
            if (!to.isAfter(from)) {
                to = to.plusDays(1);          // 23:00 - 01:00: runs into the next day
            }
        }
        Bounds bounds = p.hasBounds() ? new Bounds(p.south(), p.west(), p.north(), p.east()) : null;
        return new Criteria(blankToNull(p.q()), p.lat(), p.lng(), p.hasPoint() ? p.radiusOrDefault() : null, bounds,
                wards(p.ward()), chainId, savedBy, p.people(), p.minPrice(), p.maxPrice(), from, to,
                p.hasTimeWindow() && !Boolean.FALSE.equals(p.availableOnly()),
                Boolean.TRUE.equals(p.openNow()), Boolean.TRUE.equals(p.promotion()),
                Boolean.TRUE.equals(p.overnight()), p.sort(), p.pageOrDefault(), p.sizeOrDefault());
    }

    private static List<String> wards(List<String> chosen) {
        if (chosen == null) {
            return List.of();
        }
        return chosen.stream().filter(w -> w != null && !w.isBlank()).map(String::trim).distinct().toList();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
