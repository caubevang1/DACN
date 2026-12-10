package vn.musicbox.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import vn.musicbox.booking.service.BookingGrid;
import vn.musicbox.booking.service.BookingGrid.Cell;
import vn.musicbox.booking.service.BookingGrid.Grid;
import vn.musicbox.booking.service.BookingGrid.Hold;
import vn.musicbox.booking.service.BookingGrid.Hours;
import vn.musicbox.booking.service.BookingGrid.Room;
import vn.musicbox.booking.service.BookingPricer.Rule;

class BookingGridTests {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 14);
    private static final List<Hours> HOURS = List.of(
            new Hours(1, LocalTime.of(9, 30), LocalTime.of(2, 0)),     // Monday, overnight
            new Hours(2, LocalTime.of(0, 0), LocalTime.of(0, 0)));     // Tuesday, 24 hours
    private static final Room ROOM_1 = new Room(1, "Phòng 1", 10, "Couple box", 2, 4);
    private static final Room ROOM_2 = new Room(2, "Phòng 2", 10, "Couple box", 2, 4);
    private static final Map<Long, List<Rule>> RULES = Map.of(10L,
            List.of(new Rule(Set.of(1, 2, 3, 4, 5, 6, 7), LocalTime.of(9, 0), LocalTime.of(18, 0), 40000),
                    new Rule(Set.of(1, 2, 3, 4, 5, 6, 7), LocalTime.of(18, 0), LocalTime.of(2, 0), 50000)));

    private static Cell cell(Grid grid, int row, int hour) {
        int index = grid.columns().indexOf(grid.columns().stream()
                .filter(c -> c.getHour() == hour).findFirst().orElseThrow());
        return grid.rows().get(row).cells().get(index);
    }

    @Test
    void overnightDayRunsPastMidnightWithHalfOpenFirstHour() {
        Grid grid = BookingGrid.build(MONDAY, HOURS, List.of(ROOM_1, ROOM_2), List.of(), RULES,
                MONDAY.atStartOfDay(), false);
        assertThat(grid.columns()).hasSize(17);                          // 09:00 .. 01:00
        assertThat(grid.columns().getFirst()).isEqualTo(MONDAY.atTime(9, 0));
        assertThat(grid.columns().getLast()).isEqualTo(MONDAY.plusDays(1).atTime(1, 0));
        assertThat(cell(grid, 0, 9)).isEqualTo(new Cell("PARTIAL", List.of("CLOSED", "FREE"), List.of(40000, 40000)));
        assertThat(cell(grid, 0, 18)).isEqualTo(new Cell("FREE", List.of("FREE", "FREE"), List.of(50000, 50000)));
        assertThat(cell(grid, 0, 1).status()).isEqualTo("FREE");
    }

    @Test
    void holdsAndPastHalvesAreNotFree() {
        List<Hold> holds = List.of(new Hold(1, MONDAY.atTime(19, 0), MONDAY.atTime(20, 30)));
        Grid grid = BookingGrid.build(MONDAY, HOURS, List.of(ROOM_1, ROOM_2), holds, RULES, MONDAY.atTime(12, 10), false);
        assertThat(cell(grid, 0, 19).status()).isEqualTo("BUSY");
        assertThat(cell(grid, 0, 20)).extracting(Cell::status, Cell::halves)
                .containsExactly("PARTIAL", List.of("BUSY", "FREE"));
        assertThat(cell(grid, 1, 19).status()).isEqualTo("FREE");        // other room
        assertThat(cell(grid, 0, 11).status()).isEqualTo("PAST");
        assertThat(cell(grid, 0, 12).halves()).containsExactly("PAST", "FREE");
    }

    @Test
    void closedAndAllDay() {
        assertThat(BookingGrid.build(MONDAY.plusDays(2), HOURS, List.of(ROOM_1), List.of(), RULES,
                MONDAY.atStartOfDay(), false).columns()).isEmpty();
        assertThat(BookingGrid.build(MONDAY.plusDays(1), HOURS, List.of(ROOM_1), List.of(), RULES,
                MONDAY.atStartOfDay(), false).columns()).hasSize(24);
    }

    @Test
    void afterMidnightBelongsToThePreviousBusinessDay() {
        LocalDateTime tuesdayOneAm = MONDAY.plusDays(1).atTime(1, 0);
        // Tuesday is open 24 hours too, so 01:00 counts as Tuesday
        assertThat(BookingGrid.businessDate(HOURS, tuesdayOneAm)).isEqualTo(MONDAY.plusDays(1));
        List<Hours> mondayOnly = List.of(HOURS.getFirst());
        assertThat(BookingGrid.businessDate(mondayOnly, tuesdayOneAm)).isEqualTo(MONDAY);
        assertThat(BookingGrid.businessDate(mondayOnly, MONDAY.atTime(20, 0))).isEqualTo(MONDAY);
    }

    @Test
    void eachHalfHasItsOwnPriceAndUnpricedHalvesCanBeClosed() {
        Map<Long, List<Rule>> rules = Map.of(10L,
                List.of(new Rule(Set.of(1), LocalTime.of(9, 0), LocalTime.of(18, 30), 40000),
                        new Rule(Set.of(1), LocalTime.of(18, 30), LocalTime.of(20, 30), 50000)));
        Grid all = BookingGrid.build(MONDAY, HOURS, List.of(ROOM_1), List.of(), rules, MONDAY.atStartOfDay(), false);
        assertThat(cell(all, 0, 18).prices()).containsExactly(40000, 50000);
        assertThat(cell(all, 0, 20)).extracting(Cell::halves, Cell::prices)
                .containsExactly(List.of("FREE", "FREE"), Arrays.asList(50000, null));
        Grid priced = BookingGrid.build(MONDAY, HOURS, List.of(ROOM_1), List.of(), rules, MONDAY.atStartOfDay(), true);
        assertThat(cell(priced, 0, 20)).extracting(Cell::status, Cell::halves)
                .containsExactly("PARTIAL", List.of("FREE", "CLOSED"));
        assertThat(cell(priced, 0, 21).status()).isEqualTo("CLOSED");
    }
}
