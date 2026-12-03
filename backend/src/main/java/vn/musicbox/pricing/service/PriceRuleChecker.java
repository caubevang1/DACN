package vn.musicbox.pricing.service;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.pricing.dto.PriceDraft.RoomTypeDraft;
import vn.musicbox.pricing.dto.PriceDraft.RuleDraft;
import vn.musicbox.venue.service.Slugs;

/**
 * Rule-based price list checks, no AI:
 * <ul>
 * <li>positive prices; under 1,000 means thousands ("30" = 30,000) and is flagged as a guessed unit;</li>
 * <li>days 1..7, valid times, start != end;</li>
 * <li>no overlapping windows per room type (including past midnight and Sunday night into Monday);</li>
 * <li>every room type has a capacity (taken from venue data when known).</li>
 * </ul>
 * The worker stores problems as warnings; approval refuses drafts that still have problems.
 */
public final class PriceRuleChecker {

    private static final int DAY = 24 * 60;
    private static final int WEEK = 7 * DAY;
    private static final Pattern TIME = Pattern.compile("^(\\d{1,2})(?:[:hH.](\\d{2})?)?$");
    private static final String[] DAY_LABEL = { "", "T2", "T3", "T4", "T5", "T6", "T7", "CN" };

    private PriceRuleChecker() {
    }

    /** Known capacities keyed by normalized name ({@link #key}). */
    public record KnownRoomType(String name, int minCapacity, int maxCapacity) {
    }

    public record Checked(PriceDraft draft, List<String> problems) {
        public boolean ok() {
            return problems.isEmpty();
        }
    }

    public static String key(String roomTypeName) {
        return Slugs.normalize(roomTypeName == null ? "" : roomTypeName);
    }

    public static Checked check(PriceDraft input, Map<String, KnownRoomType> known) {
        List<String> problems = new ArrayList<>();

        // room types: merge by normalized name, reuse known names and capacities
        Map<String, RoomTypeDraft> types = new LinkedHashMap<>();
        for (RoomTypeDraft t : input.roomTypes()) {
            if (t == null || t.name() == null || t.name().isBlank()) {
                continue;
            }
            types.putIfAbsent(key(t.name()), resolve(t.name().trim(), t.minCapacity(), t.maxCapacity(), known));
        }

        List<RuleDraft> rules = new ArrayList<>();
        int index = 0;
        for (RuleDraft r : input.rules()) {
            index++;
            String label = "Dòng " + index;
            if (r == null || r.roomType() == null || r.roomType().isBlank()) {
                problems.add(label + ": thiếu loại phòng");
                continue;
            }
            RoomTypeDraft type = types.computeIfAbsent(key(r.roomType()),
                    k -> resolve(r.roomType().trim(), null, null, known));
            label = label + " (" + type.name() + ")";

            TreeSet<Integer> days = new TreeSet<>();
            if (r.days() != null) {
                for (Integer d : r.days()) {
                    if (d == null || d < 1 || d > 7) {
                        problems.add(label + ": ngày " + d + " không hợp lệ (1 = thứ 2 ... 7 = chủ nhật)");
                    } else {
                        days.add(d);
                    }
                }
            }
            if (days.isEmpty()) {
                problems.add(label + ": chưa có ngày áp dụng");
            }
            LocalTime start = parseTime(r.start());
            LocalTime end = parseTime(r.end());
            if (start == null || end == null) {
                problems.add(label + ": giờ không đúng dạng HH:mm");
            } else if (start.equals(end)) {
                problems.add(label + ": giờ bắt đầu trùng giờ kết thúc");
            }
            Integer price = r.pricePerHour();
            boolean guessed = Boolean.TRUE.equals(r.unitGuessed());
            if (price == null || price <= 0) {
                problems.add(label + ": giá phải lớn hơn 0");
            } else if (price < 1000) {
                price = price * 1000;       // "30" on the image means 30,000 VND
                guessed = true;
            }
            rules.add(new RuleDraft(type.name(), List.copyOf(days), format(start, r.start()), format(end, r.end()),
                    price, guessed));
        }
        if (rules.isEmpty()) {
            problems.add("Bảng giá chưa có dòng giá nào");
        }

        for (RoomTypeDraft t : types.values()) {
            if (t.minCapacity() == null || t.maxCapacity() == null) {
                problems.add(t.name() + ": chưa có sức chứa (số người tối thiểu, tối đa)");
            } else if (t.minCapacity() < 1 || t.maxCapacity() < t.minCapacity()) {
                problems.add(t.name() + ": sức chứa không hợp lệ");
            }
        }
        problems.addAll(overlaps(rules));

        // keep only room types that have rules
        Set<String> used = rules.stream().map(r -> key(r.roomType())).collect(Collectors.toSet());
        List<RoomTypeDraft> usedTypes = types.entrySet().stream().filter(e -> used.contains(e.getKey()))
                .map(Map.Entry::getValue).toList();
        rules.sort(Comparator.comparing((RuleDraft r) -> key(r.roomType()))
                .thenComparing(r -> r.days().isEmpty() ? 0 : r.days().getFirst())
                .thenComparing(r -> r.start() == null ? "" : r.start()));
        PriceDraft draft = new PriceDraft(input.effectiveFrom(), usedTypes, rules, blankToNull(input.notes()),
                List.copyOf(problems));
        return new Checked(draft, List.copyOf(problems));
    }

    /** Same content (ignores rule order, notes and effective date). */
    public static boolean sameRules(PriceDraft a, PriceDraft b) {
        return signature(a).equals(signature(b));
    }

    private static Set<String> signature(PriceDraft d) {
        Set<String> out = new TreeSet<>();
        for (RuleDraft r : d.rules()) {
            out.add(key(r.roomType()) + "|" + new TreeSet<>(r.days()) + "|" + r.start() + "|" + r.end() + "|"
                    + r.pricePerHour());
        }
        return out;
    }

    private static RoomTypeDraft resolve(String name, Integer min, Integer max, Map<String, KnownRoomType> known) {
        KnownRoomType k = known.get(key(name));
        if (k == null) {
            return new RoomTypeDraft(name, min, max);
        }
        return new RoomTypeDraft(k.name(), min != null ? min : k.minCapacity(), max != null ? max : k.maxCapacity());
    }

    /** Overlap on a weekly timeline (minutes from Monday 00:00); Sunday overnight wraps to Monday. */
    private static List<String> overlaps(List<RuleDraft> rules) {
        record Span(int from, int to, RuleDraft rule, int day) {
        }
        Map<String, List<Span>> byType = new LinkedHashMap<>();
        for (RuleDraft r : rules) {
            LocalTime s = parseTime(r.start());
            LocalTime e = parseTime(r.end());
            if (s == null || e == null || s.equals(e)) {
                continue;
            }
            int start = s.getHour() * 60 + s.getMinute();
            int end = e.getHour() * 60 + e.getMinute();
            int length = end > start ? end - start : end + DAY - start;
            for (int d : r.days()) {
                int from = (d - 1) * DAY + start;
                int to = from + length;
                List<Span> list = byType.computeIfAbsent(key(r.roomType()), k -> new ArrayList<>());
                if (to > WEEK) {
                    list.add(new Span(from, WEEK, r, d));
                    list.add(new Span(0, to - WEEK, r, d));
                } else {
                    list.add(new Span(from, to, r, d));
                }
            }
        }
        List<String> problems = new ArrayList<>();
        Set<String> seen = new TreeSet<>();
        for (List<Span> spans : byType.values()) {
            spans.sort(Comparator.comparingInt(Span::from));
            Span reach = null;      // furthest-reaching window so far
            for (Span cur : spans) {
                if (reach != null && cur.from() < reach.to() && reach.rule() != cur.rule()) {
                    String msg = reach.rule().roomType() + ": khung " + describe(reach.rule(), reach.day())
                            + " chồng với khung " + describe(cur.rule(), cur.day());
                    if (seen.add(msg)) {
                        problems.add(msg);
                    }
                }
                if (reach == null || cur.to() > reach.to()) {
                    reach = cur;
                }
            }
        }
        return problems;
    }

    private static String describe(RuleDraft r, int day) {
        return DAY_LABEL[day] + " " + r.start() + "–" + r.end();
    }

    /** Accepts "18:00", "9:30", "18h", "18h30", "18", "24:00" (= 00:00). */
    public static LocalTime parseTime(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = TIME.matcher(text.trim());
        if (!m.matches()) {
            return null;
        }
        int h = Integer.parseInt(m.group(1));
        int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if (h == 24 && min == 0) {
            h = 0;
        }
        if (h > 23 || min > 59) {
            return null;
        }
        return LocalTime.of(h, min);
    }

    private static String format(LocalTime t, String original) {
        return t == null ? original : String.format("%02d:%02d", t.getHour(), t.getMinute());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
