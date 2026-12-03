package vn.musicbox.pricing.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.stream.Collectors;

import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.pricing.dto.PriceDraft.RoomTypeDraft;
import vn.musicbox.pricing.dto.PriceDraft.RuleDraft;

/**
 * Line-by-line diff between the active price list and a proposed one, computed in code (no model).
 * A rule is identified by room type + days + time window; the owner accepts, edits or drops each line,
 * and {@link #apply} rebuilds the list from the current data plus the accepted lines.
 */
public final class PriceDiff {

    private PriceDiff() {
    }

    public enum Kind { ADDED, CHANGED, REMOVED, ROOM_TYPE_ADDED, ROOM_TYPE_CHANGED }

    public enum Action { ACCEPT, DROP }

    /** One change. Prices for rule lines, capacities for room type lines; "old" fields are null when added. */
    public record Line(String key, Kind kind, String roomType, List<Integer> days, String start, String end,
            Integer oldPrice, Integer newPrice, Integer oldMin, Integer oldMax, Integer newMin, Integer newMax) {
    }

    /** Owner's choice for a line; the optional values replace the proposed ones (edit). */
    public record Decision(String key, Action action, Integer pricePerHour, Integer minCapacity, Integer maxCapacity) {
    }

    public static List<Line> lines(PriceDraft current, PriceDraft proposed) {
        PriceDraft cur = current == null ? new PriceDraft(null, null, null, null, null) : current;
        List<Line> out = new ArrayList<>();

        Map<String, RoomTypeDraft> curTypes = types(cur);
        for (RoomTypeDraft t : types(proposed).values()) {
            RoomTypeDraft old = curTypes.get(PriceRuleChecker.key(t.name()));
            if (old == null) {
                out.add(new Line(typeKey(t.name()), Kind.ROOM_TYPE_ADDED, t.name(), null, null, null, null, null,
                        null, null, t.minCapacity(), t.maxCapacity()));
            } else if (!Objects.equals(old.minCapacity(), t.minCapacity())
                    || !Objects.equals(old.maxCapacity(), t.maxCapacity())) {
                out.add(new Line(typeKey(t.name()), Kind.ROOM_TYPE_CHANGED, old.name(), null, null, null, null, null,
                        old.minCapacity(), old.maxCapacity(), t.minCapacity(), t.maxCapacity()));
            }
        }

        Map<String, RuleDraft> curRules = rules(cur);
        Map<String, RuleDraft> newRules = rules(proposed);
        newRules.forEach((key, r) -> {
            RuleDraft old = curRules.get(key);
            if (old == null) {
                out.add(ruleLine(key, Kind.ADDED, r, null, r.pricePerHour()));
            } else if (!Objects.equals(old.pricePerHour(), r.pricePerHour())) {
                out.add(ruleLine(key, Kind.CHANGED, old, old.pricePerHour(), r.pricePerHour()));
            }
        });
        curRules.forEach((key, r) -> {
            if (!newRules.containsKey(key)) {
                out.add(ruleLine(key, Kind.REMOVED, r, r.pricePerHour(), null));
            }
        });
        return out;
    }

    /**
     * Current list with the accepted lines applied. Every line needs a decision; unknown keys are refused
     * (the caller compared against older data and must reload).
     */
    public static PriceDraft apply(PriceDraft current, PriceDraft proposed, Map<String, Decision> decisions) {
        PriceDraft cur = current == null ? new PriceDraft(null, null, null, null, null) : current;
        List<Line> lines = lines(cur, proposed);
        Map<String, Line> byKey = lines.stream().collect(Collectors.toMap(Line::key, l -> l, (a, b) -> a,
                LinkedHashMap::new));
        for (String key : decisions.keySet()) {
            if (!byKey.containsKey(key)) {
                throw new IllegalArgumentException("unknown line " + key);
            }
        }
        for (String key : byKey.keySet()) {
            if (!decisions.containsKey(key)) {
                throw new IllegalArgumentException("missing decision for " + key);
            }
        }

        Map<String, RoomTypeDraft> types = types(cur);
        Map<String, RuleDraft> rules = rules(cur);
        Map<String, RuleDraft> newRules = rules(proposed);
        boolean any = false;
        for (Line line : lines) {
            Decision d = decisions.get(line.key());
            if (d.action() != Action.ACCEPT) {
                continue;
            }
            any = true;
            switch (line.kind()) {
                case ROOM_TYPE_ADDED, ROOM_TYPE_CHANGED -> types.put(PriceRuleChecker.key(line.roomType()),
                        new RoomTypeDraft(line.roomType(), or(d.minCapacity(), line.newMin()),
                                or(d.maxCapacity(), line.newMax())));
                case ADDED, CHANGED -> {
                    RuleDraft r = newRules.get(line.key());
                    rules.put(line.key(), new RuleDraft(r.roomType(), r.days(), r.start(), r.end(),
                            or(d.pricePerHour(), r.pricePerHour()), r.unitGuessed() && d.pricePerHour() == null));
                }
                case REMOVED -> rules.remove(line.key());
            }
        }
        return new PriceDraft(any && proposed.effectiveFrom() != null ? proposed.effectiveFrom() : cur.effectiveFrom(),
                List.copyOf(types.values()), List.copyOf(rules.values()), null, null);
    }

    public static boolean anyAccepted(Map<String, Decision> decisions) {
        return decisions.values().stream().anyMatch(d -> d.action() == Action.ACCEPT);
    }

    static String ruleKey(RuleDraft r) {
        String days = r.days() == null ? "" : new TreeSet<>(r.days()).stream().map(String::valueOf)
                .collect(Collectors.joining(","));
        return PriceRuleChecker.key(r.roomType()) + "|" + days + "|" + r.start() + "|" + r.end();
    }

    private static String typeKey(String name) {
        return "type:" + PriceRuleChecker.key(name);
    }

    private static Map<String, RoomTypeDraft> types(PriceDraft d) {
        Map<String, RoomTypeDraft> out = new LinkedHashMap<>();
        for (RoomTypeDraft t : d.roomTypes()) {
            if (t != null && t.name() != null) {
                out.putIfAbsent(PriceRuleChecker.key(t.name()), t);
            }
        }
        return out;
    }

    private static Map<String, RuleDraft> rules(PriceDraft d) {
        Map<String, RuleDraft> out = new LinkedHashMap<>();
        for (RuleDraft r : d.rules()) {
            if (r != null && r.roomType() != null) {
                out.putIfAbsent(ruleKey(r), r);
            }
        }
        return out;
    }

    private static Line ruleLine(String key, Kind kind, RuleDraft r, Integer oldPrice, Integer newPrice) {
        List<Integer> days = r.days() == null ? List.of() : List.copyOf(new TreeSet<>(r.days()));
        return new Line(key, kind, r.roomType(), days, r.start(), r.end(), oldPrice, newPrice, null, null, null, null);
    }

    private static Integer or(Integer value, Integer fallback) {
        return value != null ? value : fallback;
    }
}
