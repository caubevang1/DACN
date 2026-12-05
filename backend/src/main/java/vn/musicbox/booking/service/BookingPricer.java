package vn.musicbox.booking.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import vn.musicbox.shared.exception.ApiException;

/**
 * Booking price from a room type's price rules, in local (Hanoi) time.
 * <ul>
 * <li>The booking is cut into 30-minute steps; each step takes the rule covering its start.</li>
 * <li>An overnight rule (end before start) belongs to its start day: "Mon 18:00 - 02:00" runs until 02:00 Tuesday,
 * the same reading as {@code price_rule_overlaps} in V2.</li>
 * <li>Consecutive steps under the same rule become one line of {@code price_detail}.</li>
 * </ul>
 */
public final class BookingPricer {

    public static final Duration STEP = Duration.ofMinutes(30);

    /** {@code days}: ISO weekdays, 1 = Monday. */
    public record Rule(Set<Integer> days, LocalTime start, LocalTime end, int pricePerHour) {
    }

    /** One {@code price_detail} line; times are local. */
    public record Line(LocalDateTime from, LocalDateTime to, int pricePerHour, int amount) {
    }

    public record Quote(int total, List<Line> lines) {
    }

    private BookingPricer() {
    }

    /** Rule covering the instant {@code at}, if any. */
    public static Optional<Rule> ruleAt(List<Rule> rules, LocalDateTime at) {
        for (Rule r : rules) {
            if (covers(r, at.toLocalDate(), at) || covers(r, at.toLocalDate().minusDays(1), at)) {
                return Optional.of(r);
            }
        }
        return Optional.empty();
    }

    private static boolean covers(Rule r, LocalDate day, LocalDateTime at) {
        if (!r.days().contains(day.getDayOfWeek().getValue())) {
            return false;
        }
        LocalDateTime from = day.atTime(r.start());
        LocalDateTime to = day.atTime(r.end());
        if (!r.end().isAfter(r.start())) {
            to = to.plusDays(1);
        }
        return !at.isBefore(from) && at.isBefore(to);
    }

    /** Price of [from, to); 400 PRICE_NOT_FOUND when a step has no rule. */
    public static Quote quote(List<Rule> rules, LocalDateTime from, LocalDateTime to) {
        List<Line> lines = new ArrayList<>();
        Rule current = null;
        LocalDateTime lineStart = from;
        int amount = 0;
        int total = 0;
        for (LocalDateTime t = from; t.isBefore(to); t = t.plus(STEP)) {
            LocalDateTime at = t;
            Rule rule = ruleAt(rules, t).orElseThrow(() -> ApiException.badRequest("PRICE_NOT_FOUND",
                    "Khung giờ " + at.toLocalTime() + " chưa có giá, vui lòng chọn giờ khác"));
            if (current != null && rule != current) {
                lines.add(new Line(lineStart, t, current.pricePerHour(), amount));
                lineStart = t;
                amount = 0;
            }
            current = rule;
            int step = rule.pricePerHour() / 2;
            amount += step;
            total += step;
        }
        if (current != null) {
            lines.add(new Line(lineStart, to, current.pricePerHour(), amount));
        }
        return new Quote(total, List.copyOf(lines));
    }
}
