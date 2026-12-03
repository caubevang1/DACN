package vn.musicbox.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.pricing.dto.PriceDraft.RoomTypeDraft;
import vn.musicbox.pricing.dto.PriceDraft.RuleDraft;
import vn.musicbox.pricing.service.PriceDiff;
import vn.musicbox.pricing.service.PriceDiff.Action;
import vn.musicbox.pricing.service.PriceDiff.Decision;
import vn.musicbox.pricing.service.PriceDiff.Kind;
import vn.musicbox.pricing.service.PriceDiff.Line;

/** Line-by-line comparison used when the owner confirms changes from their post. */
class PriceDiffTests {

    private static final List<Integer> WEEKDAYS = List.of(1, 2, 3, 4, 5);
    private static final List<Integer> WEEKEND = List.of(6, 7);

    private final PriceDraft current = new PriceDraft(null,
            List.of(new RoomTypeDraft("Phòng nhỏ", 1, 4)),
            List.of(rule("Phòng nhỏ", WEEKDAYS, "09:00", "18:00", 40000),
                    rule("Phòng nhỏ", WEEKEND, "09:00", "18:00", 50000),
                    rule("Phòng nhỏ", WEEKDAYS, "18:00", "02:00", 60000)),
            null, null);

    /** Weekday price up, weekend rule gone, new big room, small room capacity changed. */
    private final PriceDraft proposed = new PriceDraft(java.time.LocalDate.of(2027, 1, 1),
            List.of(new RoomTypeDraft("phong nho", 2, 5), new RoomTypeDraft("Phòng lớn", 6, 10)),
            List.of(rule("PHÒNG NHỎ", List.of(5, 4, 3, 2, 1), "09:00", "18:00", 45000),
                    rule("Phòng nhỏ", WEEKDAYS, "18:00", "02:00", 60000),
                    rule("Phòng lớn", WEEKDAYS, "09:00", "18:00", 90000)),
            null, null);

    @Test
    void listsEachChangeOnceAndIgnoresUnchangedRules() {
        List<Line> lines = PriceDiff.lines(current, proposed);
        assertThat(lines).extracting(Line::kind).containsExactlyInAnyOrder(Kind.ROOM_TYPE_CHANGED,
                Kind.ROOM_TYPE_ADDED, Kind.CHANGED, Kind.ADDED, Kind.REMOVED);
        Line changed = only(lines, Kind.CHANGED);
        assertThat(changed.oldPrice()).isEqualTo(40000);
        assertThat(changed.newPrice()).isEqualTo(45000);
        assertThat(changed.days()).isEqualTo(WEEKDAYS);
        assertThat(only(lines, Kind.REMOVED).days()).isEqualTo(WEEKEND);
        Line capacity = only(lines, Kind.ROOM_TYPE_CHANGED);
        assertThat(capacity.roomType()).isEqualTo("Phòng nhỏ");
        assertThat(List.of(capacity.oldMin(), capacity.oldMax(), capacity.newMin(), capacity.newMax()))
                .containsExactly(1, 4, 2, 5);
    }

    @Test
    void identicalListsHaveNoLinesAndNoActiveListMeansAllAdded() {
        assertThat(PriceDiff.lines(current, current)).isEmpty();
        assertThat(PriceDiff.lines(null, current)).extracting(Line::kind)
                .containsExactly(Kind.ROOM_TYPE_ADDED, Kind.ADDED, Kind.ADDED, Kind.ADDED);
    }

    @Test
    void appliesAcceptedAndEditedLinesOnTopOfCurrentData() {
        List<Line> lines = PriceDiff.lines(current, proposed);
        Map<String, Decision> decisions = new LinkedHashMap<>();
        for (Line l : lines) {
            Action action = l.kind() == Kind.REMOVED || l.kind() == Kind.ROOM_TYPE_CHANGED ? Action.DROP : Action.ACCEPT;
            Integer price = l.kind() == Kind.CHANGED ? 42000 : null;
            decisions.put(l.key(), new Decision(l.key(), action, price, null, null));
        }
        PriceDraft result = PriceDiff.apply(current, proposed, decisions);

        assertThat(result.effectiveFrom()).isEqualTo(java.time.LocalDate.of(2027, 1, 1));
        assertThat(result.roomTypes()).extracting(RoomTypeDraft::name).containsExactly("Phòng nhỏ", "Phòng lớn");
        assertThat(result.roomTypes().getFirst().maxCapacity()).isEqualTo(4);      // capacity change dropped
        assertThat(result.rules()).extracting(RuleDraft::pricePerHour).containsExactlyInAnyOrder(42000, 50000, 60000,
                90000);                                                              // weekend rule kept, price edited
    }

    @Test
    void droppingEverythingKeepsCurrentDataAndUnknownLinesAreRefused() {
        List<Line> lines = PriceDiff.lines(current, proposed);
        Map<String, Decision> drop = new LinkedHashMap<>();
        lines.forEach(l -> drop.put(l.key(), new Decision(l.key(), Action.DROP, null, null, null)));
        PriceDraft result = PriceDiff.apply(current, proposed, drop);
        assertThat(PriceDiff.anyAccepted(drop)).isFalse();
        assertThat(result.rules()).containsExactlyInAnyOrderElementsOf(current.rules());

        Map<String, Decision> missing = new LinkedHashMap<>(drop);
        missing.remove(lines.getFirst().key());
        assertThatThrownBy(() -> PriceDiff.apply(current, proposed, missing)).isInstanceOf(IllegalArgumentException.class);
        Map<String, Decision> unknown = new LinkedHashMap<>(drop);
        unknown.put("x", new Decision("x", Action.ACCEPT, null, null, null));
        assertThatThrownBy(() -> PriceDiff.apply(current, proposed, unknown)).isInstanceOf(IllegalArgumentException.class);
    }

    private static Line only(List<Line> lines, Kind kind) {
        return lines.stream().filter(l -> l.kind() == kind).findFirst().orElseThrow();
    }

    private static RuleDraft rule(String type, List<Integer> days, String start, String end, int price) {
        return new RuleDraft(type, days, start, end, price, false);
    }
}
