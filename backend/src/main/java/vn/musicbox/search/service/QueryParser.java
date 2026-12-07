package vn.musicbox.search.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import vn.musicbox.search.dto.SearchDtos.Chip;
import vn.musicbox.search.dto.SearchDtos.SearchFilters;

/**
 * Rule-based reading of a search sentence ("phòng cho 6 người dưới 200k ở Cầu Giấy tối nay").
 * Works on the normalized text (no diacritics); each understood phrase is blanked out, what remains is the leftover.
 * Wards come from the database, so only real values are produced.
 */
public final class QueryParser {

    /** Parse output; leftover is the text the rules did not understand (stop words removed). */
    public record Parsed(SearchFilters filters, List<String> understood, String leftover) {
    }

    private record Ward(String name, String norm) {
    }

    private static final String B = "(?<![a-z0-9])";
    private static final String E = "(?![a-z0-9])";
    private static final String POD = "(sang|trua|chieu|toi|dem|khuya)";
    private static final String DAYS = "hom nay|ngay mai|ngay kia|thu (?:2|3|4|5|6|7|hai|ba|tu|nam|sau|bay)"
            + "|t[2-7]|chu nhat|cuoi tuan";
    /** hour, then "h"/"gio" with optional minutes, or ":mm" */
    private static final String T = "(\\d{1,2})\\s*(?:(h|gio)\\s*(\\d{2})?|:(\\d{2}))?";
    private static final String AMT = "(\\d+(?:[.,]\\d+)*)\\s*(k|nghin|ngan|tr|trieu|d|dong|vnd)?";
    private static final String PER = "(?:\\s*(?:1|mot)?\\s*(?:h|gio|tieng)(?![a-z0-9:]))?";

    private static final Pattern NEAR = Pattern.compile(B + "gan (day|toi|minh|nha|em|anh|nhat)" + E);
    private static final Pattern ME = Pattern.compile(B + "(?:(?:cho|giup|ho) toi|toi (?:muon|can|dang|tim))" + E);
    private static final Pattern OPEN_NOW = Pattern.compile(
            B + "(?:(?:dang|con) mo(?: cua)?|mo cua (?:bay gio|luc nay)|ngay bay gio|bay gio)" + E);
    private static final Pattern CHEAP = Pattern.compile(B + "(?:re nhat|gia re|re)" + E);
    private static final Pattern POD_DAY = Pattern.compile(B + POD + "\\s+(nay|mai|" + DAYS + ")" + E);
    private static final Pattern DAY_ONLY = Pattern.compile(B + "(?:ngay\\s+)?(" + DAYS + ")" + E);
    private static final Pattern POD_HINT = Pattern.compile(B + POD + E);
    /** text before a "toi" that ends with a time, as in "8h toi 10h" */
    private static final Pattern ENDS_WITH_TIME = Pattern.compile("\\d\\s*(?:h|gio)?\\s*(?:\\d{2})?\\s*$");
    private static final Pattern STARTS_WITH_DIGIT = Pattern.compile("^\\s*\\d");
    private static final Pattern POD_ONLY = Pattern.compile(B + "(?:buoi\\s+)?" + POD + E);
    private static final Pattern PEOPLE_RANGE = Pattern.compile(
            B + "(\\d{1,2})\\s*(?:-|den|toi)\\s*(\\d{1,2})\\s*(?:nguoi|ng|ban|dua)" + E);
    private static final Pattern PEOPLE = Pattern.compile(
            B + "(\\d{1,2})\\s*(?:nguoi|ng|ban|dua|thanh vien|mem)" + E);
    private static final Pattern PEOPLE_GROUP = Pattern.compile(B + "(?:nhom|cho|team|hoi|doan)\\s*(\\d{1,2})" + E);
    private static final Pattern PEOPLE_WORD = Pattern.compile(
            B + "(hai|ba|bon|nam|sau|bay|tam|chin|muoi)\\s*(?:nguoi|ng|ban|dua)" + E);
    private static final Pattern COUPLE = Pattern.compile(B + "(?:cap doi|couple|hai dua)" + E);
    private static final Pattern PRICE_RANGE = Pattern.compile(
            B + "(?:tu\\s*)?" + AMT + "\\s*(?:-|den|toi)\\s*" + AMT + PER + E);
    private static final Pattern PRICE_MAX = Pattern.compile(
            B + "(?:duoi|khong qua|toi da|max|it hon|chi|<=?)\\s*" + AMT + PER + E);
    private static final Pattern PRICE_MIN = Pattern.compile(
            B + "(?:tren|tu|it nhat|toi thieu|min|>=?)\\s*" + AMT + PER + E);
    private static final Pattern PRICE_BARE = Pattern.compile(
            B + "(?:khoang|tam|gia)?\\s*(\\d+(?:[.,]\\d+)*)\\s*(k|nghin|ngan|tr|trieu|dong|vnd)" + PER + E);
    private static final Pattern TIME_RANGE = Pattern.compile(
            B + "(?:tu\\s*)?" + T + "\\s*(?:-|den|toi)\\s*" + T + "(?:\\s*" + POD + ")?" + E);
    private static final Pattern TIME = Pattern.compile(
            B + "(?:luc|tu|khoang|vao)?\\s*" + T + "(?:\\s*" + POD + ")?" + E);
    private static final Pattern THOUSANDS = Pattern.compile("\\d{1,3}(?:[.,]\\d{3})+");

    private static final Set<String> STOP = Set.copyOf(Arrays.asList("music", "box", "musicbox", "mb", "phong", "quan", "karaoke",
            "kara", "hat", "cho", "o", "tai", "tim", "kiem", "can", "muon", "minh", "chung", "voi", "va", "co",
            "khong", "nao", "gia", "mot", "gio", "h", "tieng", "nhe", "a", "oi", "di", "choi", "de", "the", "nhung",
            "cac", "dau", "duoc", "la", "ban", "ah", "giup", "xin", "hay", "nhom", "nguoi", "re", "dep", "tot", "hon",
            "hoac", "khu", "vuc", "buoi", "luc", "vao", "khoang", "ngay", "toi", "em", "anh", "nay", "mo", "cua",
            "con", "dang", "phuong", "p", "q", "-", ",", ".", ":", "<", ">", "1", "ok", "trong"));

    private static final Map<String, Integer> NUMBER_WORDS = Map.of("hai", 2, "ba", 3, "bon", 4, "nam", 5,
            "sau", 6, "bay", 7, "tam", 8, "chin", 9, "muoi", 10);
    private static final Map<String, Integer> DAY_WORDS = Map.ofEntries(Map.entry("2", 1), Map.entry("hai", 1),
            Map.entry("3", 2), Map.entry("ba", 2), Map.entry("4", 3), Map.entry("tu", 3), Map.entry("5", 4),
            Map.entry("nam", 4), Map.entry("6", 5), Map.entry("sau", 5), Map.entry("7", 6), Map.entry("bay", 6));
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final String[] WEEKDAY = { "T2", "T3", "T4", "T5", "T6", "T7", "CN" };

    private final List<Ward> wards;

    public QueryParser(Collection<String> wardNames) {
        this.wards = wardNames.stream()
                .filter(w -> w != null && !w.isBlank())
                .map(w -> new Ward(w, TextNorm.norm(w)))
                .sorted(Comparator.comparingInt((Ward w) -> w.norm().length()).reversed())
                .toList();
    }

    public Parsed parse(String text, LocalDateTime now) {
        return new Run(TextNorm.norm(text), now).run();
    }

    /** One parse: mutable state over the normalized text. */
    private final class Run {

        private String s;
        private final LocalDateTime now;
        private String ward;
        private Integer people;
        private Integer minPrice;
        private Integer maxPrice;
        private LocalDate date;
        private String pod;
        private LocalTime from;
        private LocalTime to;
        private boolean openNow;
        private boolean nearMe;
        private String sort;

        Run(String s, LocalDateTime now) {
            this.s = " " + s + " ";
            this.now = now;
        }

        Parsed run() {
            readWard();
            consume(NEAR, m -> {
                nearMe = true;
                if ("nhat".equals(m.group(1))) {
                    sort = "distance";
                }
                return true;
            });
            consume(ME, m -> true);
            consume(OPEN_NOW, m -> openNow = true);
            consume(CHEAP, m -> {
                sort = "price";
                return true;
            });
            consume(PEOPLE_RANGE, m -> setPeople(Integer.parseInt(m.group(2))));
            consume(PEOPLE, m -> setPeople(Integer.parseInt(m.group(1))));
            consume(PEOPLE_WORD, m -> setPeople(NUMBER_WORDS.get(m.group(1))));
            consume(COUPLE, m -> setPeople(2));
            consume(PEOPLE_GROUP, m -> setPeople(Integer.parseInt(m.group(1))));
            consume(POD_DAY, m -> {
                pod = m.group(1);
                date = dayOf(m.group(2));
                return date != null;
            });
            consume(DAY_ONLY, m -> (date = date != null ? date : dayOf(m.group(1))) != null);
            if (pod == null) {
                pod = podHint();
            }
            // times before prices, so "từ 10h" is not read as a price
            consume(TIME_RANGE, m -> {
                String p = m.group(9) != null ? m.group(9) : pod;
                LocalTime a = time(m, 1, p);
                LocalTime b = time(m, 5, p);
                if (a == null || b == null || !(hasUnit(m, 1) || hasUnit(m, 5))) {
                    return false;
                }
                if (!b.isAfter(a) && b.getHour() < 12 && b.getHour() + 12 > a.getHour()) {
                    b = b.plusHours(12);      // "20h-10h" read as 20:00-22:00
                }
                from = a;
                to = b;
                return true;
            });
            consume(TIME, m -> {
                if (from != null || !hasUnit(m, 1)) {
                    return false;
                }
                LocalTime a = time(m, 1, m.group(5) != null ? m.group(5) : pod);
                if (a == null) {
                    return false;
                }
                from = a;
                to = a.plusHours(2);
                return true;
            });
            consume(PRICE_RANGE, m -> {
                String unit = m.group(2) != null ? m.group(2) : m.group(4);
                Integer a = vnd(m.group(1), unit);
                Integer b = vnd(m.group(3), m.group(4) != null ? m.group(4) : unit);
                if (a == null || b == null || a > b) {
                    return false;
                }
                minPrice = a;
                maxPrice = b;
                return true;
            });
            consume(PRICE_MAX, m -> (maxPrice = vnd(m.group(1), m.group(2))) != null);
            consume(PRICE_MIN, m -> (minPrice = vnd(m.group(1), m.group(2))) != null);
            consume(PRICE_BARE, m -> maxPrice == null && (maxPrice = vnd(m.group(1), m.group(2))) != null);
            consume(POD_ONLY, m -> {
                if (pod == null) {
                    pod = m.group(1);
                }
                return true;
            });
            return result();
        }

        /** Part of day mentioned anywhere, not consumed; "toi" between two times is "tới" (to), not evening. */
        private String podHint() {
            Matcher m = POD_HINT.matcher(s);
            while (m.find()) {
                if ("toi".equals(m.group(1)) && ENDS_WITH_TIME.matcher(s.substring(0, m.start())).find()
                        && STARTS_WITH_DIGIT.matcher(s.substring(m.end())).find()) {
                    continue;
                }
                return m.group(1);
            }
            return null;
        }

        private void readWard() {
            for (Ward w : wards) {
                Pattern p = Pattern.compile(B + "(?:(?:o|tai|khu vuc|khu|phuong|quan|p|q)\\s+)*"
                        + Pattern.quote(w.norm()) + E);
                Matcher m = p.matcher(s);
                if (m.find()) {
                    ward = w.name();
                    blank(m.start(), m.end());
                    return;
                }
            }
        }

        private boolean setPeople(Integer n) {
            if (n == null || n < 1 || n > 50) {
                return false;
            }
            people = n;
            return true;
        }

        private LocalDate dayOf(String word) {
            LocalDate today = now.toLocalDate();
            return switch (word) {
                case "nay", "hom nay" -> today;
                case "mai", "ngay mai" -> today.plusDays(1);
                case "ngay kia" -> today.plusDays(2);
                case "chu nhat" -> next(DayOfWeek.SUNDAY);
                case "cuoi tuan" -> today.getDayOfWeek().getValue() >= 6 ? today : next(DayOfWeek.SATURDAY);
                default -> {
                    String key = word.startsWith("thu ") ? word.substring(4) : word.startsWith("t") ? word.substring(1)
                            : word;
                    Integer d = DAY_WORDS.get(key);
                    yield d == null ? null : next(DayOfWeek.of(d));
                }
            };
        }

        private LocalDate next(DayOfWeek d) {
            LocalDate today = now.toLocalDate();
            int diff = (d.getValue() - today.getDayOfWeek().getValue() + 7) % 7;
            return today.plusDays(diff);
        }

        private static boolean hasUnit(Matcher m, int g) {
            return m.group(g + 1) != null || m.group(g + 3) != null;
        }

        /** Hour from groups g..g+3; afternoon words or a small hour without one mean PM; minutes rounded down to 30. */
        private LocalTime time(Matcher m, int g, String partOfDay) {
            int h = Integer.parseInt(m.group(g));
            String mm = m.group(g + 2) != null ? m.group(g + 2) : m.group(g + 3);
            int min = mm == null ? 0 : Integer.parseInt(mm);
            if (h > 24 || min > 59) {
                return null;
            }
            if (partOfDay == null) {
                if (h >= 1 && h <= 8) {
                    h += 12;            // "8h" for a music box means 20:00
                }
            } else if (Set.of("chieu", "toi").contains(partOfDay) && h < 12) {
                h += 12;
            } else if (Set.of("dem", "khuya").contains(partOfDay) && h >= 5 && h < 12) {
                h += 12;
            }
            return LocalTime.of(h % 24, min < 30 ? 0 : 30);
        }

        private Parsed result() {
            if (from == null && pod != null) {
                LocalTime[] w = podWindow(pod);
                from = w[0];
                to = w[1];
            }
            if (from != null && date == null) {
                date = now.toLocalDate();
            }
            String leftover = Arrays.stream(s.strip().split("\\s+"))
                    .filter(Predicate.not(String::isBlank))
                    .filter(w -> !STOP.contains(w))
                    .collect(Collectors.joining(" "));
            SearchFilters f = new SearchFilters(null, ward, people, minPrice, maxPrice, date,
                    from == null ? null : from.format(HM), to == null ? null : to.format(HM),
                    openNow ? Boolean.TRUE : null, nearMe ? Boolean.TRUE : null, sort);
            return new Parsed(f, labels(f, now.toLocalDate()), leftover);
        }

        /** Replaces each accepted match with spaces (same length, so positions stay valid). */
        private void consume(Pattern p, Predicate<Matcher> accept) {
            Matcher m = p.matcher(s);
            List<int[]> spans = new ArrayList<>();
            while (m.find()) {
                if (accept.test(m)) {
                    spans.add(new int[] { m.start(), m.end() });
                }
            }
            spans.forEach(sp -> blank(sp[0], sp[1]));
        }

        private void blank(int start, int end) {
            s = s.substring(0, start) + " ".repeat(end - start) + s.substring(end);
        }
    }

    /** "Đã hiểu" chips shown under the search box, one per understood filter. */
    public static List<String> labels(SearchFilters f, LocalDate today) {
        return chips(f, today).stream().map(Chip::label).toList();
    }

    public static List<Chip> chips(SearchFilters f, LocalDate today) {
        List<Chip> chips = new ArrayList<>();
        if (f.people() != null) {
            chips.add(new Chip(f.people() + " người", List.of("people")));
        }
        if (f.minPrice() != null && f.maxPrice() != null) {
            chips.add(new Chip(money(f.minPrice()) + "–" + money(f.maxPrice()) + "/giờ", List.of("minPrice", "maxPrice")));
        } else if (f.maxPrice() != null) {
            chips.add(new Chip("dưới " + money(f.maxPrice()) + "/giờ", List.of("maxPrice")));
        } else if (f.minPrice() != null) {
            chips.add(new Chip("từ " + money(f.minPrice()) + "/giờ", List.of("minPrice")));
        }
        if (f.ward() != null) {
            chips.add(new Chip(f.ward(), List.of("ward")));
        }
        if (f.from() != null && f.to() != null && f.date() != null) {
            chips.add(new Chip(dayLabel(f.date(), today) + " " + f.from() + "–" + f.to(), List.of("date", "from", "to")));
        } else if (f.date() != null) {
            chips.add(new Chip(dayLabel(f.date(), today) + " (chọn thêm giờ để lọc)", List.of("date")));
        }
        if (Boolean.TRUE.equals(f.openNow())) {
            chips.add(new Chip("đang mở cửa", List.of("openNow")));
        }
        if (Boolean.TRUE.equals(f.nearMe())) {
            chips.add(new Chip("gần bạn", List.of("lat", "lng", "radiusKm")));
        }
        if ("price".equals(f.sort())) {
            chips.add(new Chip("giá thấp trước", List.of("sort")));
        }
        return List.copyOf(chips);
    }

    private static String dayLabel(LocalDate d, LocalDate today) {
        if (d.equals(today)) {
            return "hôm nay";
        }
        if (d.equals(today.plusDays(1))) {
            return "ngày mai";
        }
        return WEEKDAY[d.getDayOfWeek().getValue() - 1] + ", " + d.format(DateTimeFormatter.ofPattern("dd/MM"));
    }

    private static LocalTime[] podWindow(String pod) {
        return switch (pod) {
            case "sang" -> new LocalTime[] { LocalTime.of(9, 0), LocalTime.of(12, 0) };
            case "trua" -> new LocalTime[] { LocalTime.of(11, 0), LocalTime.of(14, 0) };
            case "chieu" -> new LocalTime[] { LocalTime.of(14, 0), LocalTime.of(18, 0) };
            case "dem", "khuya" -> new LocalTime[] { LocalTime.of(22, 0), LocalTime.MIDNIGHT };
            default -> new LocalTime[] { LocalTime.of(18, 0), LocalTime.of(22, 0) };
        };
    }

    /** Amount in dong: "200k", "200 nghìn", "200.000", "0.2tr"; a bare small number means thousands. Null if implausible. */
    static Integer vnd(String number, String unit) {
        double v;
        if (THOUSANDS.matcher(number).matches()) {
            v = Double.parseDouble(number.replaceAll("[.,]", ""));
        } else {
            try {
                v = Double.parseDouble(number.replace(',', '.'));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (unit == null) {
            v = v < 1000 ? v * 1000 : v;
        } else {
            switch (unit) {
                case "k", "nghin", "ngan" -> v *= 1000;
                case "tr", "trieu" -> v *= 1_000_000;
                default -> {
                }
            }
        }
        long r = Math.round(v);
        return r < 10_000 || r > 2_000_000 ? null : (int) r;
    }

    static String money(int vnd) {
        if (vnd >= 1_000_000) {
            String tr = String.valueOf(vnd / 1_000_000.0).replace('.', ',');
            return (tr.endsWith(",0") ? tr.substring(0, tr.length() - 2) : tr) + "tr";
        }
        return vnd % 1000 == 0 ? vnd / 1000 + "k" : String.format("%,d", vnd).replace(',', '.') + "đ";
    }
}
