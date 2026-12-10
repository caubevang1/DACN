package vn.musicbox.venue.service;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import vn.musicbox.venue.dto.HourRange;

/** Checks a weekly schedule; shared by the owner editor and opening-hours proposals. */
public final class OpeningHoursRules {

    private static final int DAY = 24 * 60;
    private static final int WEEK = 7 * DAY;

    private OpeningHoursRules() {
    }

    /** By weekday, then opening time. */
    public static List<HourRange> sorted(List<HourRange> hours) {
        return hours.stream()
                .sorted(Comparator.comparingInt(HourRange::weekday).thenComparing(HourRange::open))
                .toList();
    }

    /**
     * Problems in Vietnamese, empty when the schedule is valid: weekday 1-7, times HH:mm, open = close only for
     * 00:00 - 00:00, and no overlap on the weekly timeline (Sunday overnight wraps to Monday).
     */
    public static List<String> problems(List<HourRange> hours) {
        record Span(int from, int to, HourRange h) {
        }
        List<String> problems = new ArrayList<>();
        List<Span> spans = new ArrayList<>();
        for (HourRange h : hours) {
            if (h.weekday() < 1 || h.weekday() > 7) {
                problems.add("Ngày trong tuần không hợp lệ: " + h.weekday());
                continue;
            }
            Integer o = minutes(h.open());
            Integer c = minutes(h.close());
            if (o == null || c == null) {
                problems.add(label(h) + ": giờ phải có dạng HH:mm");
                continue;
            }
            if (o.equals(c) && o != 0) {
                problems.add(label(h) + ": giờ mở trùng giờ đóng (mở cả ngày thì nhập 00:00 – 00:00)");
                continue;
            }
            int length = c > o ? c - o : c - o + DAY;
            int from = (h.weekday() - 1) * DAY + o;
            spans.add(new Span(from, from + length, h));
        }
        spans.sort(Comparator.comparingInt(Span::from));
        for (int i = 0; i < spans.size(); i++) {
            for (int j = i + 1; j < spans.size(); j++) {
                Span a = spans.get(i);
                Span b = spans.get(j);
                boolean overlap = intersects(a.from(), a.to(), b.from(), b.to())
                        || intersects(a.from() + WEEK, a.to() + WEEK, b.from(), b.to())
                        || intersects(a.from(), a.to(), b.from() + WEEK, b.to() + WEEK);
                if (overlap) {
                    problems.add(label(a.h()) + " chồng lên " + label(b.h()));
                }
            }
        }
        return problems;
    }

    private static Integer minutes(String hhmm) {
        if (hhmm == null || !hhmm.matches("([01][0-9]|2[0-3]):[0-5][0-9]")) {
            return null;
        }
        try {
            LocalTime t = LocalTime.parse(hhmm);
            return t.getHour() * 60 + t.getMinute();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static boolean intersects(int aFrom, int aTo, int bFrom, int bTo) {
        return aFrom < bTo && bFrom < aTo;
    }

    private static String label(HourRange h) {
        String day = h.weekday() == 7 ? "Chủ nhật" : "Thứ " + (h.weekday() + 1);
        return day + " " + h.open() + " – " + h.close();
    }
}
