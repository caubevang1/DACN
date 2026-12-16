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
 * <li>Bookings use 30-minute slots, but rates may change at any minute or at local midnight.</li>
 * <li>An overnight rule (end before start) belongs to its start day: "Mon 18:00 - 02:00" runs until 02:00 Tuesday,
 * the same reading as {@code price_rule_overlaps} in V2.</li>
 * <li>Consecutive steps under the same rule become one line of {@code price_detail}.</li>
 * </ul>
 */
public final class BookingPricer {

    public static final Duration STEP = Duration.ofMinutes(30);

    /** {@code days}: ISO weekdays, 1 = Monday. */
    public record Rule(Set<Integer> days, LocalTime start, LocalTime end, int pricePerHour,
            Long listId, LocalDate validOn) {
        public Rule(Set<Integer> days, LocalTime start, LocalTime end, int pricePerHour) {
            this(days, start, end, pricePerHour, null, null);
        }
    }

    /** One {@code price_detail} line; times are local. */
    public record Line(LocalDateTime from, LocalDateTime to, int pricePerHour, int amount, Long listId) {
        public Line(LocalDateTime from, LocalDateTime to, int pricePerHour, int amount) {
            this(from, to, pricePerHour, amount, null);
        }
    }

    public record Quote(int total, List<Line> lines) {
    }

    private BookingPricer() {
    }

    /** Rule covering the instant {@code at}, if any. */
    public static Optional<Rule> ruleAt(List<Rule> rules, LocalDateTime at) {
        for (Rule r : rules) {
            if (r.validOn() != null && !r.validOn().equals(at.toLocalDate())) continue;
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

    /** Clip a rule at its end, or at midnight when a new price list may take over. */
    private static LocalDateTime boundary(Rule rule, LocalDateTime start, LocalDateTime limit) {
        LocalDateTime end = start.toLocalDate().atTime(rule.end());
        if (!end.isAfter(start)) end = end.plusDays(1);
        LocalDateTime midnight = start.toLocalDate().plusDays(1).atStartOfDay();
        if (end.isAfter(midnight)) end = midnight;
        return end.isBefore(limit) ? end : limit;
    }

    /** Equivalent hourly rate for one complete half hour. A gap makes the half unavailable. */
    public static Integer halfRate(List<Rule> rules, LocalDateTime start) {
        LocalDateTime end = start.plus(STEP);
        long weighted = 0;
        for (LocalDateTime t = start; t.isBefore(end);) {
            Rule rule = ruleAt(rules, t).orElse(null);
            if (rule == null) return null;
            LocalDateTime next = boundary(rule, t, end);
            weighted += Duration.between(t, next).toMinutes() * rule.pricePerHour();
            t = next;
        }
        return Math.toIntExact(Math.round(weighted / 30.0));
    }

    /** Sum minute-weighted rates, rounding the running total to whole dong to avoid per-line drift. */
    public static Quote quote(List<Rule> rules, LocalDateTime from, LocalDateTime to) {
        List<Line> lines = new ArrayList<>();
        long weighted = 0;
        int total = 0;
        for (LocalDateTime t = from; t.isBefore(to);) {
            Rule rule = ruleAt(rules, t).orElse(null);
            if (rule == null) {
                throw ApiException.badRequest("PRICE_NOT_FOUND",
                        "Khung giờ " + t.toLocalTime() + " chưa có giá, vui lòng chọn giờ khác");
            }
            LocalDateTime next = boundary(rule, t, to);
            weighted += Duration.between(t, next).toMinutes() * rule.pricePerHour();
            if (weighted > (long) Integer.MAX_VALUE * 60) {
                throw ApiException.badRequest("PRICE_TOO_HIGH", "Tổng tiền vượt mức hỗ trợ");
            }
            int updated = (int) ((weighted + 30) / 60);
            int amount = updated - total;
            LocalDateTime lineStart = t;
            if (!lines.isEmpty() && lines.getLast().pricePerHour() == rule.pricePerHour()
                    && java.util.Objects.equals(lines.getLast().listId(), rule.listId())) {
                Line last = lines.removeLast();
                lineStart = last.from();
                amount += last.amount();
            }
            lines.add(new Line(lineStart, next, rule.pricePerHour(), amount, rule.listId()));
            total = updated;
            t = next;
        }
        return new Quote(total, lines);
    }
}
