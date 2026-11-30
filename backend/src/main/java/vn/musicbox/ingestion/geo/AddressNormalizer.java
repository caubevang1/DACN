package vn.musicbox.ingestion.geo;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import vn.musicbox.venue.service.Slugs;

/**
 * Chuẩn hóa địa chỉ bằng quy tắc: bỏ "Việt Nam", mã bưu chính, viết đầy đủ chữ viết tắt, thêm "Hà Nội".
 * Ca khó (không có số nhà, có lời mô tả "gần...", quá ngắn) mới cần nhờ mô hình ngôn ngữ.
 */
public final class AddressNormalizer {

    private static final String NOT_LETTER = "(?<![\\p{L}\\p{N}])";
    private static final List<Replacement> ABBREVIATIONS = List.of(
            new Replacement(NOT_LETTER + "Ngh\\.\\s*", "Ngách "),
            new Replacement(NOT_LETTER + "Ng\\.\\s*", "Ngõ "),
            new Replacement(NOT_LETTER + "Đ\\.\\s*", "Đường "),
            new Replacement(NOT_LETTER + "Q\\.\\s*", "Quận "),
            new Replacement(NOT_LETTER + "(?:TP|Tp|tp)\\.?\\s*(?=Hà Nội|Ha Noi|HN)", ""),
            new Replacement(NOT_LETTER + "HN(?![\\p{L}\\p{N}])", "Hà Nội"));
    /**
     * "P." viết tắt cho cả Phố lẫn Phường: ở đoạn đầu (ngay sau số nhà, ngõ: "86 P. Hạ Yên Quyết") là tên phố,
     * ở các đoạn sau dấu phẩy ("..., P. Dịch Vọng, Q. Cầu Giấy") là phường.
     */
    private static final Pattern P_ABBREVIATION = Pattern.compile(NOT_LETTER + "P\\.\\s*");
    private static final Pattern COUNTRY = Pattern.compile("(?i),?\\s*(Việt Nam|Viet Nam|Vietnam)\\s*$");
    private static final Pattern POSTAL = Pattern.compile("(?<![\\d/])\\d{5,6}(?![\\d/])");
    private static final Pattern HOUSE_NUMBER = Pattern.compile("^(?i)(số\\s*)?\\d+[a-zA-Z]?(/\\d+[a-zA-Z]?)*\\s+");
    private static final Pattern DESCRIPTIVE = Pattern.compile("\\b(gan|doi dien|canh|tang \\d|sau)\\b");

    private record Replacement(Pattern pattern, String with) {
        Replacement(String regex, String with) {
            this(Pattern.compile(regex), with);
        }
    }

    private AddressNormalizer() {
    }

    public static String normalize(String raw) {
        String s = raw == null ? "" : raw.replaceAll("\\s+", " ").trim();
        s = COUNTRY.matcher(s).replaceAll("");
        s = POSTAL.matcher(s).replaceAll("");
        for (Replacement r : ABBREVIATIONS) {
            s = r.pattern().matcher(s).replaceAll(r.with());
        }
        Set<String> seen = new LinkedHashSet<>();
        List<String> parts = new ArrayList<>();
        String[] segments = s.split(",");
        for (int i = 0; i < segments.length; i++) {
            String p = P_ABBREVIATION.matcher(segments[i]).replaceAll(i == 0 ? "Phố " : "Phường ")
                    .replaceAll("\\s+", " ").trim();
            if (!p.isEmpty() && seen.add(Slugs.normalize(p))) {
                parts.add(p);
            }
        }
        if (parts.stream().noneMatch(p -> Slugs.normalize(p).matches("(thanh pho |tp )?ha noi"))) {
            parts.add("Hà Nội");
        }
        return String.join(", ", parts);
    }

    /** Địa chỉ chưa đủ để tra tọa độ chính xác bằng quy tắc. */
    public static boolean isHard(String normalized) {
        String n = Slugs.normalize(normalized);
        return !normalized.matches(".*\\d.*") || normalized.split(",").length < 3 || DESCRIPTIVE.matcher(n).find();
    }

    /** Bỏ số nhà ở đầu để tra lần hai theo tên phố (tọa độ gần đúng). */
    public static String withoutHouseNumber(String normalized) {
        return HOUSE_NUMBER.matcher(normalized).replaceFirst("");
    }

    /** Phường của quán có xuất hiện trong các tên khu vực của kết quả tra cứu không. */
    public static boolean sameWard(String ward, List<String> areas) {
        if (ward == null || ward.isBlank()) {
            return false;
        }
        String w = Slugs.normalize(ward).replaceFirst("^(phuong|xa|thi tran) ", "");
        return areas.stream().map(Slugs::normalize).anyMatch(a -> a.equals(w) || a.endsWith(" " + w));
    }
}
