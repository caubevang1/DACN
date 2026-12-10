package vn.musicbox.booking.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import vn.musicbox.booking.service.BookingPricer.Rule;

/**
 * Booking grid of one business day, in local time: one row per room, one column per hour, each hour split into
 * two half-hour halves (bookings sit on a 30-minute grid).
 * <p>
 * The business day D is made of the opening-hour rows of D's weekday; an overnight row runs into D+1
 * (00:00 - 00:00 is 24 hours). Hours past midnight therefore belong to the previous day's grid.
 */
public final class BookingGrid {

    public static final String FREE = "FREE";
    public static final String BUSY = "BUSY";
    public static final String CLOSED = "CLOSED";
    public static final String PAST = "PAST";
    public static final String PARTIAL = "PARTIAL";

    public record Hours(int weekday, LocalTime open, LocalTime close) {
    }

    public record Window(LocalDateTime from, LocalDateTime to) {

        boolean contains(LocalDateTime start, LocalDateTime end) {
            return !start.isBefore(from) && !end.isAfter(to);
        }
    }

    public record Room(long id, String name, long roomTypeId, String roomType, int minCapacity, int maxCapacity) {
    }

    /** A booking holding a room over [from, to). */
    public record Hold(long roomId, LocalDateTime from, LocalDateTime to) {
    }

    /**
     * {@code status}: FREE, BUSY, CLOSED, PAST when both halves agree, otherwise PARTIAL. {@code prices}: hourly
     * price of each half, null where no price rule applies.
     */
    public record Cell(String status, List<String> halves, List<Integer> prices) {
    }

    public record Row(Room room, List<Cell> cells) {
    }

    public record Grid(List<LocalDateTime> columns, List<Row> rows) {
    }

    private BookingGrid() {
    }

    /** Opening windows of business day {@code date}, sorted. */
    public static List<Window> windows(List<Hours> hours, LocalDate date) {
        int weekday = date.getDayOfWeek().getValue();
        return hours.stream()
                .filter(h -> h.weekday() == weekday)
                .map(h -> {
                    LocalDateTime from = date.atTime(h.open());
                    LocalDateTime to = date.atTime(h.close());
                    return new Window(from, h.close().isAfter(h.open()) ? to : to.plusDays(1));
                })
                .sorted(Comparator.comparing(Window::from))
                .toList();
    }

    /** Business day a booking starting at {@code start} belongs to (after midnight: often the day before). */
    public static LocalDate businessDate(List<Hours> hours, LocalDateTime start) {
        LocalDate before = start.toLocalDate().minusDays(1);
        boolean inPrevious = windows(hours, before).stream().anyMatch(w -> w.contains(start, start));
        boolean inToday = windows(hours, start.toLocalDate()).stream().anyMatch(w -> w.contains(start, start));
        return inPrevious && !inToday ? before : start.toLocalDate();
    }

    /**
     * Builds the grid. Halves starting before {@code cutoff} are PAST; a half is CLOSED unless it lies inside an
     * opening window, BUSY when a hold overlaps it. With {@code pricedOnly}, a free half without a price is CLOSED.
     */
    public static Grid build(LocalDate date, List<Hours> hours, List<Room> rooms, List<Hold> holds,
            Map<Long, List<Rule>> rulesByType, LocalDateTime cutoff, boolean pricedOnly) {
        List<Window> windows = windows(hours, date);
        if (windows.isEmpty()) {
            return new Grid(List.of(), rooms.stream().map(r -> new Row(r, List.<Cell>of())).toList());
        }
        LocalDateTime first = windows.getFirst().from().truncatedTo(ChronoUnit.HOURS);
        LocalDateTime last = windows.stream().map(Window::to).max(Comparator.naturalOrder()).orElseThrow();
        if (!last.truncatedTo(ChronoUnit.HOURS).equals(last)) {
            last = last.truncatedTo(ChronoUnit.HOURS).plusHours(1);
        }
        List<LocalDateTime> columns = new ArrayList<>();
        for (LocalDateTime c = first; c.isBefore(last); c = c.plusHours(1)) {
            columns.add(c);
        }
        List<Row> rows = new ArrayList<>();
        for (Room room : rooms) {
            List<Rule> rules = rulesByType.getOrDefault(room.roomTypeId(), List.of());
            List<Hold> roomHolds = holds.stream().filter(h -> h.roomId() == room.id()).toList();
            List<Cell> cells = new ArrayList<>(columns.size());
            for (LocalDateTime c : columns) {
                List<String> halves = new ArrayList<>(2);
                List<Integer> prices = new ArrayList<>(2);
                for (LocalDateTime start : List.of(c, c.plusMinutes(30))) {
                    Integer price = BookingPricer.ruleAt(rules, start).map(Rule::pricePerHour).orElse(null);
                    String status = half(start, windows, roomHolds, cutoff);
                    halves.add(pricedOnly && price == null && FREE.equals(status) ? CLOSED : status);
                    prices.add(price);
                }
                boolean same = halves.getFirst().equals(halves.getLast());
                cells.add(new Cell(same ? halves.getFirst() : PARTIAL, halves, prices));
            }
            rows.add(new Row(room, cells));
        }
        return new Grid(columns, rows);
    }

    private static String half(LocalDateTime start, List<Window> windows, List<Hold> holds, LocalDateTime cutoff) {
        LocalDateTime end = start.plusMinutes(30);
        if (windows.stream().noneMatch(w -> w.contains(start, end))) {
            return CLOSED;
        }
        if (holds.stream().anyMatch(h -> h.from().isBefore(end) && h.to().isAfter(start))) {
            return BUSY;
        }
        return start.isBefore(cutoff) ? PAST : FREE;
    }
}
