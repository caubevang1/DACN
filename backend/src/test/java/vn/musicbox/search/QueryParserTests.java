package vn.musicbox.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import vn.musicbox.search.dto.SearchDtos.SearchFilters;
import vn.musicbox.search.service.QueryParser;
import vn.musicbox.search.service.QueryParser.Parsed;

/** Rule parser; "now" is Thursday 10/12/2026 10:00. */
class QueryParserTests {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 10, 0);
    private static final LocalDate TODAY = NOW.toLocalDate();
    private final QueryParser parser = new QueryParser(
            List.of("Cầu Giấy", "Nghĩa Đô", "Mai Dịch", "Dịch Vọng", "Phú Diễn", "Đống Đa", "Hoàn Kiếm"));

    private Parsed parse(String text) {
        return parser.parse(text, NOW);
    }

    @Test
    void doneWhenSentence() {
        Parsed p = parse("phòng cho 6 người dưới 200k ở Cầu Giấy");
        SearchFilters f = p.filters();
        assertThat(f.people()).isEqualTo(6);
        assertThat(f.maxPrice()).isEqualTo(200_000);
        assertThat(f.ward()).isEqualTo("Cầu Giấy");
        assertThat(p.leftover()).isEmpty();
        assertThat(p.understood()).containsExactly("6 người", "dưới 200k/giờ", "Cầu Giấy");
    }

    @Test
    void withoutDiacritics() {
        Parsed p = parse("6 nguoi duoi 200k cau giay");
        assertThat(p.filters().people()).isEqualTo(6);
        assertThat(p.filters().maxPrice()).isEqualTo(200_000);
        assertThat(p.filters().ward()).isEqualTo("Cầu Giấy");
        assertThat(p.leftover()).isEmpty();
    }

    @Test
    void groupAndTonight() {
        Parsed p = parse("nhóm 8 bạn tối nay");
        assertThat(p.filters().people()).isEqualTo(8);
        assertThat(p.filters().date()).isEqualTo(TODAY);
        assertThat(p.filters().from()).isEqualTo("18:00");
        assertThat(p.filters().to()).isEqualTo("22:00");
        assertThat(p.understood()).contains("hôm nay 18:00–22:00");
    }

    @Test
    void priceForms() {
        assertThat(parse("music box 100-150k").filters()).satisfies(f -> {
            assertThat(f.minPrice()).isEqualTo(100_000);
            assertThat(f.maxPrice()).isEqualTo(150_000);
        });
        assertThat(parse("trên 150 nghìn").filters().minPrice()).isEqualTo(150_000);
        assertThat(parse("dưới 200.000đ/giờ").filters().maxPrice()).isEqualTo(200_000);
        assertThat(parse("khoảng 0.2tr").filters().maxPrice()).isEqualTo(200_000);
        assertThat(parse("giá 90k").filters().maxPrice()).isEqualTo(90_000);
        assertThat(parse("dưới 200k/giờ").leftover()).isEmpty();
    }

    @Test
    void times() {
        assertThat(parse("20h-22h thứ 7").filters()).satisfies(f -> {
            assertThat(f.date()).isEqualTo(LocalDate.of(2026, 12, 12));
            assertThat(f.from()).isEqualTo("20:00");
            assertThat(f.to()).isEqualTo("22:00");
        });
        assertThat(parse("lúc 8h tối mai").filters()).satisfies(f -> {
            assertThat(f.date()).isEqualTo(TODAY.plusDays(1));
            assertThat(f.from()).isEqualTo("20:00");
            assertThat(f.to()).isEqualTo("22:00");
        });
        assertThat(parse("tối 10h").filters().from()).isEqualTo("22:00");
        assertThat(parse("từ 8h đến 10h").filters()).satisfies(f -> {
            assertThat(f.from()).isEqualTo("20:00");
            assertThat(f.to()).isEqualTo("22:00");
        });
        assertThat(parse("8h tới 10h tối").filters()).satisfies(f -> {
            assertThat(f.from()).isEqualTo("20:00");
            assertThat(f.to()).isEqualTo("22:00");
        });
        assertThat(parse("20h45").filters().from()).isEqualTo("20:30");
        assertThat(parse("chiều chủ nhật").filters()).satisfies(f -> {
            assertThat(f.date()).isEqualTo(LocalDate.of(2026, 12, 13));
            assertThat(f.from()).isEqualTo("14:00");
            assertThat(f.to()).isEqualTo("18:00");
        });
    }

    @Test
    void hourIsNotAPrice() {
        Parsed p = parse("từ 10h");
        assertThat(p.filters().minPrice()).isNull();
        assertThat(p.filters().from()).isEqualTo("10:00");
    }

    @Test
    void dayWithoutTimeIsOnlyAHint() {
        Parsed p = parse("cuối tuần");
        assertThat(p.filters().date()).isEqualTo(LocalDate.of(2026, 12, 12));
        assertThat(p.filters().from()).isNull();
        assertThat(p.understood()).containsExactly("T7, 12/12 (chọn thêm giờ để lọc)");
    }

    @Test
    void openNearCheap() {
        Parsed p = parse("quán đang mở cửa gần tôi");
        assertThat(p.filters().openNow()).isTrue();
        assertThat(p.filters().nearMe()).isTrue();
        assertThat(p.leftover()).isEmpty();
        Parsed cheap = parse("rẻ nhất ở Nghĩa Đô");
        assertThat(cheap.filters().sort()).isEqualTo("price");
        assertThat(cheap.filters().ward()).isEqualTo("Nghĩa Đô");
    }

    @Test
    void peopleForms() {
        assertThat(parse("cặp đôi").filters().people()).isEqualTo(2);
        assertThat(parse("2-4 người").filters().people()).isEqualTo(4);
        assertThat(parse("năm người").filters().people()).isEqualTo(5);
        assertThat(parse("cho 6").filters().people()).isEqualTo(6);
    }

    @Test
    void wardNamedLikeADayWord() {
        Parsed p = parse("Mai Dịch");
        assertThat(p.filters().ward()).isEqualTo("Mai Dịch");
        assertThat(p.filters().date()).isNull();
    }

    @Test
    void venueNamesAreLeftOver() {
        Parsed p = parse("Si Mê");
        assertThat(p.understood()).isEmpty();
        assertThat(p.leftover()).isEqualTo("si me");
        assertThat(parse("phòng đẹp view hồ").leftover()).isEqualTo("view ho");
    }

    @Test
    void mixed() {
        Parsed p = parse("dưới 200k 8h tối nay cho 4 người ở dich vong");
        assertThat(p.filters()).satisfies(f -> {
            assertThat(f.maxPrice()).isEqualTo(200_000);
            assertThat(f.people()).isEqualTo(4);
            assertThat(f.ward()).isEqualTo("Dịch Vọng");
            assertThat(f.from()).isEqualTo("20:00");
            assertThat(f.date()).isEqualTo(TODAY);
        });
        assertThat(p.leftover()).isEmpty();
    }
}
