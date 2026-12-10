package vn.musicbox.venue.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/** Venue search response types. Prices in VND per hour. */
public final class VenueDtos {

    private VenueDtos() {
    }

    /** One venue in search results. */
    /** Venue avatar as shown: URL (null = none) and where it comes from ("UPLOAD", "FANPAGE" or null). */
    public record AvatarView(String url, String source) {

        /** From both keys: the uploaded picture wins over the fanpage one. */
        public static AvatarView of(long venueId, String uploadedKey, String fanpageKey) {
            String shown = uploadedKey != null ? uploadedKey : fanpageKey;
            return new AvatarView(urlOf(venueId, shown), shown == null ? null : uploadedKey != null ? "UPLOAD" : "FANPAGE");
        }

        /**
         * Public URL of a stored key ({@code avatars/<uuid>.<ext>}), null without a picture. Part of the key goes
         * in the query, so a new picture gets a new URL and the image can be cached for a year.
         */
        public static String urlOf(long venueId, String key) {
            if (key == null) {
                return null;
            }
            String name = key.substring(key.lastIndexOf('/') + 1);
            return "/api/venues/%d/avatar?v=%s".formatted(venueId, name.length() > 8 ? name.substring(0, 8) : name);
        }
    }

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
            /** Any current event, including closures and hour changes */
            boolean hasActiveEvent,
            /** A current PROMOTION event (the "deal" badge) */
            boolean hasPromotion,
            /** Claimed by a verified owner */
            boolean hasOwner,
            /** Uploaded picture or fanpage profile picture; null = show the monogram */
            String avatarUrl,
            /** When open: closing time of the current range ("until 02:00"); null when closed or open 24 hours */
            LocalTime closesAt,
            /** When closed: next opening within a week ("opens at 14:00"); null when open or without hours */
            LocalDateTime opensAt) {
    }

    public record VenuePage(List<VenueSummary> items, long total, int page, int size) {
    }

    public record ChainRef(String slug, String name) {
    }

    /** Chain on the venue page, with how many of its venues are active. */
    public record ChainInfo(String slug, String name, long activeVenues) {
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
            ChainInfo chain,
            String fanpageUrl,
            int minBookingMinutes,
            boolean openNow,
            List<OpeningHour> openingHours,
            List<RoomTypeView> roomTypes,
            PriceListView priceList,
            List<EventView> events,
            /** Already claimed by a verified owner (hides the "claim this venue" link) */
            boolean hasOwner,
            /** Has an owner who takes online bookings (the owner may switch it off) */
            boolean onlineBooking,
            /** Uploaded picture or fanpage profile picture; null = show the monogram */
            String avatarUrl) {
    }

    /** weekday: 1 = Monday ... 7 = Sunday; close <= open means overnight, 00:00 - 00:00 means 24 hours. */
    public record OpeningHour(int weekday, LocalTime open, LocalTime close, boolean overnight) {
    }

    /** rooms: active rooms of this type (0 when the venue has not listed its rooms). */
    public record RoomTypeView(long id, String name, int minCapacity, int maxCapacity, int rooms) {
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

    /**
     * venues: active venues; closedVenues: how many have stopped operating. fanpageUrl: the page most of its venues
     * share, null when they have their own. latestClose: latest closing time in the week ("03:00"), "24/24" when a
     * venue never closes, null without hours.
     */
    public record ChainDetail(String slug, String name, List<VenueSummary> venues, long closedVenues,
            String fanpageUrl, String latestClose) {
    }
}
