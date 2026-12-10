package vn.musicbox.llm;

import java.util.List;

/**
 * Structured model output (JSON matching these records).
 * Flags are Boolean, not boolean: Jackson 3 rejects null for primitives and models sometimes omit fields.
 * Dates and times stay strings (yyyy-MM-dd, HH:mm) and are validated later: models often drift from the format.
 */
public final class LlmResults {

    private LlmResults() {
    }

    /** Price list image. */
    public record PriceListResult(Boolean isPriceList, Double confidence, String effectiveFrom,
            List<RoomTypeItem> roomTypes, List<RuleItem> rules, String notes) {
    }

    public record RoomTypeItem(String name, Integer minCapacity, Integer maxCapacity) {
    }

    /** One price cell: room type, days (1 = Monday ... 7 = Sunday), time window, price per hour (VND). */
    public record RuleItem(String roomType, List<Integer> days, String start, String end, Integer pricePerHour,
            Boolean unitGuessed) {
    }

    /** Post: classification and extraction in one call. {@code openingHours}: a new regular weekly schedule. */
    public record PostResult(String category, Double confidence, PriceListResult priceList, List<EventItem> events,
            OpeningHoursResult openingHours, String reason) {
    }

    /** The whole new week; a weekday without a range is closed. effectiveFrom yyyy-MM-dd or null. */
    public record OpeningHoursResult(List<HoursItem> ranges, String effectiveFrom) {
    }

    /** days: 1 = Monday ... 7 = Sunday; open/close HH:mm, close <= open runs past midnight. */
    public record HoursItem(List<Integer> days, String open, String close) {
    }

    /** type: PROMOTION, TEMP_CLOSED, HOURS_CHANGE, OPENING, OTHER. */
    public record EventItem(String type, String title, String conditions, String startDate, String endDate) {
    }

    /** Whether two venues are the same place. */
    public record DuplicateVerdict(Boolean same, Double confidence, String reason) {
    }

    /** Normalized address (hard cases: no house number, messy abbreviations). */
    public record AddressResult(String address, String ward, Double confidence) {
    }

    /**
     * Filters read from a search sentence; null = not mentioned. date yyyy-MM-dd, from/to HH:mm,
     * keywords = words that look like a venue name or street.
     */
    public record SearchIntentResult(String ward, Integer people, Integer minPrice, Integer maxPrice, String date,
            String from, String to, Boolean openNow, Boolean nearMe, String sort, String keywords) {
    }
}
