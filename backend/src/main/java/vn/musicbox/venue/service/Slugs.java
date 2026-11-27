package vn.musicbox.venue.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Chuẩn hóa tên tiếng Việt: bỏ dấu, chữ thường; sinh slug cho đường dẫn. */
public final class Slugs {

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private Slugs() {
    }

    /** "Đậm Sô  Music" -> "dam so music" (cùng quy tắc với chains.normalized_name trong seed). */
    public static String normalize(String text) {
        String noMarks = MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("");
        noMarks = noMarks.replace('đ', 'd').replace('Đ', 'D');
        return SPACES.matcher(noMarks.toLowerCase(Locale.ROOT).trim()).replaceAll(" ");
    }

    /** "Quán Thử Đống Đa (CS2)" -> "quan-thu-dong-da-cs2"; chuỗi rỗng sau chuẩn hóa -> "quan". */
    public static String slugify(String text) {
        String slug = NON_ALNUM.matcher(normalize(text)).replaceAll("-").replaceAll("(^-+|-+$)", "");
        if (slug.length() > 80) {
            slug = slug.substring(0, 80).replaceAll("-+$", "");
        }
        return slug.isEmpty() ? "quan" : slug;
    }
}
