package vn.musicbox.search.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Lower case, no Vietnamese diacritics, punctuation turned into spaces (keeps digits and . , - : < >). */
final class TextNorm {

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NOISE = Pattern.compile("[^a-z0-9.,\\-:<>]+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private TextNorm() {
    }

    static String norm(String s) {
        if (s == null) {
            return "";
        }
        String t = s.replace('đ', 'd').replace('Đ', 'D');
        t = MARKS.matcher(Normalizer.normalize(t, Normalizer.Form.NFD)).replaceAll("");
        t = NOISE.matcher(t.toLowerCase(Locale.ROOT)).replaceAll(" ");
        return SPACES.matcher(t).replaceAll(" ").strip();
    }
}
