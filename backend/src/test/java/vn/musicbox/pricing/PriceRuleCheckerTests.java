package vn.musicbox.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.pricing.dto.PriceDraft.RoomTypeDraft;
import vn.musicbox.pricing.dto.PriceDraft.RuleDraft;
import vn.musicbox.pricing.service.PriceRuleChecker;
import vn.musicbox.pricing.service.PriceRuleChecker.Checked;
import vn.musicbox.pricing.service.PriceRuleChecker.KnownRoomType;

class PriceRuleCheckerTests {

    private static final Map<String, KnownRoomType> KNOWN = Map.of(
            PriceRuleChecker.key("Couple box"), new KnownRoomType("Couple box", 1, 2));

    @Test
    void validTableWithOvernightRulesPasses() {
        Checked c = check(List.of(type("couple BOX", null, null)), List.of(
                rule("Couple Box", List.of(1, 2, 3, 4), "09:00", "18:00", 30000),
                rule("Couple Box", List.of(1, 2, 3, 4), "18:00", "02:00", 50000),
                rule("Couple Box", List.of(5, 6, 7), "9h", "18h", 40000),
                rule("Couple Box", List.of(5, 6, 7), "18:00", "02:00", 60000)));
        assertThat(c.problems()).isEmpty();
        // names and capacities come from the venue's data; times normalized to HH:mm
        assertThat(c.draft().roomTypes()).containsExactly(new RoomTypeDraft("Couple box", 1, 2));
        assertThat(c.draft().rules()).extracting(RuleDraft::start).contains("09:00");
    }

    @Test
    void shortPricesAreReadAsThousandsAndFlagged() {
        Checked c = check(List.of(type("VIP", 4, 8)), List.of(rule("VIP", List.of(1, 2, 3, 4, 5, 6, 7), "10:00", "22:00", 30)));
        assertThat(c.problems()).isEmpty();
        assertThat(c.draft().rules().getFirst().pricePerHour()).isEqualTo(30000);
        assertThat(c.draft().rules().getFirst().unitGuessed()).isTrue();
    }

    @Test
    void overlappingWindowsAreReported() {
        Checked c = check(List.of(type("VIP", 4, 8)), List.of(
                rule("VIP", List.of(1, 2, 3, 4, 5), "09:00", "18:00", 50000),
                rule("VIP", List.of(5), "17:00", "23:00", 70000)));
        assertThat(c.problems()).singleElement().asString().contains("T6 09:00–18:00", "T6 17:00–23:00");
    }

    @Test
    void overnightSundaySpillsIntoMonday() {
        Checked c = check(List.of(type("VIP", 4, 8)), List.of(
                rule("VIP", List.of(7), "20:00", "03:00", 50000),
                rule("VIP", List.of(1), "00:00", "12:00", 40000)));
        assertThat(c.problems()).singleElement().asString().contains("CN 20:00–03:00");
    }

    @Test
    void invalidRowsAndMissingCapacityAreReported() {
        Checked c = check(List.of(), List.of(
                rule("Phòng mới", List.of(8), "25:00", "10:00", -5),
                rule("Phòng mới", List.of(), "10:00", "10:00", 20000)));
        assertThat(c.problems()).anyMatch(p -> p.contains("ngày 8"))
                .anyMatch(p -> p.contains("giờ không đúng"))
                .anyMatch(p -> p.contains("giá phải lớn hơn 0"))
                .anyMatch(p -> p.contains("chưa có ngày"))
                .anyMatch(p -> p.contains("trùng giờ kết thúc"))
                .anyMatch(p -> p.contains("Phòng mới: chưa có sức chứa"));
    }

    @Test
    void sameRulesIgnoreOrderAndNames() {
        PriceDraft a = new PriceDraft(null, List.of(), List.of(
                rule("Couple box", List.of(2, 1), "09:00", "18:00", 30000),
                rule("Couple box", List.of(5), "18:00", "02:00", 60000)), null, null);
        PriceDraft b = new PriceDraft(null, List.of(), List.of(
                rule("couple box", List.of(5), "18:00", "02:00", 60000),
                rule("COUPLE BOX", List.of(1, 2), "09:00", "18:00", 30000)), "ghi chú", null);
        assertThat(PriceRuleChecker.sameRules(a, b)).isTrue();
        PriceDraft c = new PriceDraft(null, List.of(), List.of(
                rule("Couple box", List.of(1, 2), "09:00", "18:00", 35000),
                rule("Couple box", List.of(5), "18:00", "02:00", 60000)), null, null);
        assertThat(PriceRuleChecker.sameRules(a, c)).isFalse();
    }

    private static Checked check(List<RoomTypeDraft> types, List<RuleDraft> rules) {
        return PriceRuleChecker.check(new PriceDraft(null, types, rules, null, null), KNOWN);
    }

    private static RoomTypeDraft type(String name, Integer min, Integer max) {
        return new RoomTypeDraft(name, min, max);
    }

    private static RuleDraft rule(String type, List<Integer> days, String start, String end, int price) {
        return new RuleDraft(type, days, start, end, price, false);
    }
}
