package vn.musicbox.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import vn.musicbox.ingestion.geo.AddressNormalizer;
import vn.musicbox.ingestion.geo.GeoMath;
import vn.musicbox.review.service.OfficialPage;

class AddressAndPageRulesTests {

    @Test
    void abbreviationsPostalCodeAndCountryAreNormalized() {
        assertThat(AddressNormalizer.normalize("12 Ng. 34 Trần Thái Tông,  P. Dịch Vọng, Q. Cầu Giấy, TP. Hà Nội 100000, Việt Nam"))
                .isEqualTo("12 Ngõ 34 Trần Thái Tông, Phường Dịch Vọng, Quận Cầu Giấy, Hà Nội");
        // "P." in the first segment is a street (how Google Maps writes Hanoi addresses)
        assertThat(AddressNormalizer.normalize("2 Ng. 82 P. Dịch Vọng Hậu, Cầu Giấy, Hà Nội 10000, Việt Nam"))
                .isEqualTo("2 Ngõ 82 Phố Dịch Vọng Hậu, Cầu Giấy, Hà Nội");
        assertThat(AddressNormalizer.normalize("5 Ngh. 2/10 Đ. Láng, Đống Đa, HN"))
                .isEqualTo("5 Ngách 2/10 Đường Láng, Đống Đa, Hà Nội");
        assertThat(AddressNormalizer.normalize("88 Phố Huế, Hai Bà Trưng"))
                .isEqualTo("88 Phố Huế, Hai Bà Trưng, Hà Nội");
    }

    @Test
    void hardAddressesNeedTheModel() {
        assertThat(AddressNormalizer.isHard("12 Ngõ 34 Trần Thái Tông, Phường Dịch Vọng, Hà Nội")).isFalse();
        assertThat(AddressNormalizer.isHard("Ngõ chợ Khâm Thiên, Hà Nội")).isTrue();
        assertThat(AddressNormalizer.isHard("Tầng 3, gần ĐH Quốc Gia, 144 Xuân Thủy, Hà Nội")).isTrue();
        assertThat(AddressNormalizer.withoutHouseNumber("12B/3 Trần Thái Tông, Cầu Giấy, Hà Nội"))
                .isEqualTo("Trần Thái Tông, Cầu Giấy, Hà Nội");
    }

    @Test
    void wardMatchingIgnoresAccentsAndPrefixes() {
        assertThat(AddressNormalizer.sameWard("Phường Cầu Giấy", List.of("Quận Cầu Giấy", "Dịch Vọng"))).isTrue();
        assertThat(AddressNormalizer.sameWard("Ô Chợ Dừa", List.of("Phường Ô Chợ Dừa"))).isTrue();
        assertThat(AddressNormalizer.sameWard("Ba Đình", List.of("Đống Đa"))).isFalse();
    }

    @Test
    void distancesAndHanoiBounds() {
        assertThat(GeoMath.meters(21.0285, 105.8542, 21.0285, 105.8552)).isBetween(100.0, 106.0);
        assertThat(GeoMath.inHanoi(21.0285, 105.8542)).isTrue();
        assertThat(GeoMath.inHanoi(10.7769, 106.7009)).isFalse();
    }

    @Test
    void officialFanpageMatching() {
        String page = "https://www.facebook.com/LiciMusicBox";
        assertThat(OfficialPage.matches("https://m.facebook.com/licimusicbox/posts/123?ref=x", page)).isTrue();
        assertThat(OfficialPage.matches("https://facebook.com/LiciMusicBox", page)).isTrue();
        assertThat(OfficialPage.matches("https://www.facebook.com/LiciMusicBoxFake/posts/1", page)).isFalse();
        assertThat(OfficialPage.matches("https://www.facebook.com/share/18GX2BP5qo/", page)).isFalse();
        assertThat(OfficialPage.matches(null, page)).isFalse();
        String profile = "https://www.facebook.com/profile.php?id=61550000000001";
        assertThat(OfficialPage.matches("https://www.facebook.com/permalink.php?story_fbid=9&id=61550000000001", profile)).isTrue();
        assertThat(OfficialPage.matches("https://www.facebook.com/permalink.php?story_fbid=9&id=999", profile)).isFalse();
    }
}
