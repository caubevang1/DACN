package vn.musicbox.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import vn.musicbox.booking.service.BookingPricer;
import vn.musicbox.booking.service.BookingPricer.Line;
import vn.musicbox.booking.service.BookingPricer.Quote;
import vn.musicbox.booking.service.BookingPricer.Rule;
import vn.musicbox.shared.exception.ApiException;

class BookingPricerTests {

    /** Mon-Thu: 40k until 18:00, 50k from 18:00 to 02:00; Fri-Sun: 60k from 09:00 to 02:00. */
    private static final List<Rule> RULES = List.of(
            new Rule(Set.of(1, 2, 3, 4), LocalTime.of(9, 0), LocalTime.of(18, 0), 40000),
            new Rule(Set.of(1, 2, 3, 4), LocalTime.of(18, 0), LocalTime.of(2, 0), 50000),
            new Rule(Set.of(5, 6, 7), LocalTime.of(9, 0), LocalTime.of(2, 0), 60000));

    // 2026-12-14 is a Monday
    private static LocalDateTime at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 12, day, hour, minute);
    }

    @Test
    void oneWindow() {
        Quote q = BookingPricer.quote(RULES, at(14, 10, 0), at(14, 12, 0));
        assertThat(q.total()).isEqualTo(80000);
        assertThat(q.lines()).containsExactly(new Line(at(14, 10, 0), at(14, 12, 0), 40000, 80000));
    }

    @Test
    void spansTwoPriceWindows() {
        Quote q = BookingPricer.quote(RULES, at(14, 17, 0), at(14, 19, 0));
        assertThat(q.total()).isEqualTo(90000);
        assertThat(q.lines()).containsExactly(
                new Line(at(14, 17, 0), at(14, 18, 0), 40000, 40000),
                new Line(at(14, 18, 0), at(14, 19, 0), 50000, 50000));
    }

    @Test
    void halfHoursArePricedByHalf() {
        assertThat(BookingPricer.quote(RULES, at(14, 17, 0), at(14, 18, 30)).total()).isEqualTo(40000 + 25000);
    }

    @Test
    void pastMidnightStaysOnTheStartDaysRule() {
        // Thursday 23:00 - Friday 01:00: Thursday's 18:00-02:00 rule, not Friday's
        Quote q = BookingPricer.quote(RULES, at(17, 23, 0), at(18, 1, 0));
        assertThat(q.total()).isEqualTo(100000);
        assertThat(q.lines()).containsExactly(new Line(at(17, 23, 0), at(18, 1, 0), 50000, 100000));

        // Sunday 23:00 - Monday 01:00: Sunday's rule runs into Monday
        assertThat(BookingPricer.quote(RULES, at(20, 23, 0), at(21, 1, 0)).total()).isEqualTo(120000);
    }

    @Test
    void changesInsideHalfHourAreProratedAndGapsCannotBeBooked() {
        Rule first = new Rule(Set.of(1), LocalTime.of(9, 0), LocalTime.of(18, 15), 40000);
        Rule second = new Rule(Set.of(1), LocalTime.of(18, 15), LocalTime.of(23, 0), 80000);
        assertThat(BookingPricer.halfRate(List.of(first), at(14, 18, 0))).isNull();
        assertThat(BookingPricer.halfRate(List.of(first, second), at(14, 18, 0))).isEqualTo(60000);
        assertThat(BookingPricer.quote(List.of(first, second), at(14, 18, 0), at(14, 19, 0)).total()).isEqualTo(70000);
    }

    @Test
    void stepWithoutRuleIsRefused() {
        assertThatThrownBy(() -> BookingPricer.quote(RULES, at(14, 1, 30), at(14, 3, 0)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.code()).isEqualTo("PRICE_NOT_FOUND");
                    assertThat(e.getMessage()).contains("02:00");
                });
    }
}
