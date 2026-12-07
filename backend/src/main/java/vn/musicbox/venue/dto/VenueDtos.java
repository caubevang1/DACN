package vn.musicbox.venue.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/** Venue search response types. Prices in VND per hour. */
public final class VenueDtos {

    private VenueDtos() {
    }

    /** One venue in search results. */
    public record VenueSummary(
            long id,
            String slug,
            String name,
            String address,
            String ward,
            Double lat,
            Double lng,
            /** Distance to the search point (m); null without a location filter */
            Integer distanceM,
            ChainRef chain,
            /** Min/max price among matching price rules; null when the venue has no price list */
            Integer priceFrom,
            Integer priceTo,
            LocalDate priceConfirmedAt,
            boolean openNow,
            boolean hasActiveEvent) {
    }

    public record VenuePage(List<VenueSummary> items, long total, int page, int size) {
    }

    public record ChainRef(String slug, String name) {
    }

    public record WardCount(String ward, long venues) {
    }

    /** Venue merged into another: the frontend redirects to {@code redirectTo}. */
    public record MergedVenue(String status, String redirectTo) {
    }

    public record VenueDetail(
            long id,
            String slug,
            String name,
            /** ACTIVE or CLOSED (closed venues stay reachable by their old URL) */
            String status,
            String address,
            String ward,
            Double lat,
            Double lng,
            String phone,
            ChainRef chain,
            String fanpageUrl,
            int minBookingMinutes,
            boolean openNow,
            List<OpeningHour> openingHours,
            List<RoomTypeView> roomTypes,
            PriceListView priceList,
            List<EventView> events,
            /** Already claimed by a verified owner (hides the "claim this venue" link) */
            boolean hasOwner) {
    }

    /** weekday: 1 = Monday ... 7 = Sunday; close <= open means overnight, 00:00 - 00:00 means 24 hours. */
    public record OpeningHour(int weekday, LocalTime open, LocalTime close, boolean overnight) {
    }

    public record RoomTypeView(long id, String name, int minCapacity, int maxCapacity) {
    }

    public record PriceListView(
            long id,
            /** AI, OWNER, OWNER_CONFIRMED, ADMIN */
            String origin,
            LocalDate effectiveFrom,
            LocalDate confirmedAt,
            /** Confirmed more than 90 days ago: show a "may have changed" label */
            boolean stale,
            SourceView source,
            List<PriceGroup> groups) {
    }

    /** channel: UPLOAD, APIFY, GRAPH_API... (APIFY/GRAPH_API = read from the fanpage, not confirmed by the venue). */
    public record SourceView(String kind, String channel, String url, OffsetDateTime postedAt,
            OffsetDateTime collectedAt) {
    }

    /** Price rules of one room type. */
    public record PriceGroup(long roomTypeId, String roomType, int minCapacity, int maxCapacity, List<PriceRuleView> rules) {
    }

    /** end <= start means past midnight. */
    public record PriceRuleView(List<Integer> days, LocalTime start, LocalTime end, int pricePerHour,
            boolean unitGuessed) {
    }

    public record EventView(long id, String type, String title, String conditions, LocalDate startDate,
            LocalDate endDate, boolean endGuessed, String sourceUrl, String sourceChannel) {
    }

    public record ChainDetail(String slug, String name, List<VenueSummary> venues) {
    }
}
