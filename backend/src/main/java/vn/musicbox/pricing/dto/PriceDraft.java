package vn.musicbox.pricing.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Draft price list: PRICE_LIST proposal content ({@code proposals.content}) and the admin's edited version.
 * Times "HH:mm"; days 1 = Monday ... 7 = Sunday; prices per hour in VND.
 * {@code warnings}: rule violations found when the proposal was created (not sent back on approval).
 */
public record PriceDraft(LocalDate effectiveFrom, List<RoomTypeDraft> roomTypes, List<RuleDraft> rules, String notes,
        List<String> warnings) {

    public PriceDraft {
        roomTypes = roomTypes == null ? List.of() : roomTypes;
        rules = rules == null ? List.of() : rules;
        warnings = warnings == null ? List.of() : warnings;
    }

    public PriceDraft withWarnings(List<String> newWarnings) {
        return new PriceDraft(effectiveFrom, roomTypes, rules, notes, newWarnings);
    }

    public record RoomTypeDraft(String name, Integer minCapacity, Integer maxCapacity) {
    }

    /** {@code unitGuessed}: the image said "30" without a unit (null means false). */
    public record RuleDraft(String roomType, List<Integer> days, String start, String end, Integer pricePerHour,
            Boolean unitGuessed) {

        public RuleDraft {
            unitGuessed = Boolean.TRUE.equals(unitGuessed);
        }
    }
}
