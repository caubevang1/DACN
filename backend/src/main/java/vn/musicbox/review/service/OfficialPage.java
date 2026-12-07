package vn.musicbox.review.service;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Whether a post URL belongs to the venue's official fanpage ({@code venue_pages.page_url}). */
public final class OfficialPage {

    private static final Pattern PROFILE_ID = Pattern.compile("[?&]id=(\\d+)");

    private OfficialPage() {
    }

    /** Posts collected from venue_pages (Apify, Graph API) are official by origin; others are matched by URL. */
    public static boolean isOfficial(String channel, String sourceUrl, String pageUrl) {
        return "APIFY".equals(channel) || "GRAPH_API".equals(channel) || matches(sourceUrl, pageUrl);
    }

    public static boolean matches(String sourceUrl, String pageUrl) {
        if (sourceUrl == null || pageUrl == null || sourceUrl.isBlank() || pageUrl.isBlank()) {
            return false;
        }
        Matcher pageId = PROFILE_ID.matcher(pageUrl);
        if (pageUrl.contains("profile.php") && pageId.find()) {
            Matcher sourceId = PROFILE_ID.matcher(sourceUrl);
            return host(sourceUrl).equals(host(pageUrl)) && sourceId.find() && sourceId.group(1).equals(pageId.group(1));
        }
        String page = path(pageUrl);
        String source = path(sourceUrl);
        return !page.isEmpty() && (source.equals(page) || source.startsWith(page + "/"));
    }

    private static String host(String url) {
        String s = strip(url);
        int slash = s.indexOf('/');
        return slash < 0 ? s : s.substring(0, slash);
    }

    /** "https://m.facebook.com/LiciMusicBox/posts/1?x=y" -> "facebook.com/licimusicbox/posts/1". */
    private static String path(String url) {
        String s = strip(url);
        int q = s.indexOf('?');
        if (q >= 0) {
            s = s.substring(0, q);
        }
        int hash = s.indexOf('#');
        if (hash >= 0) {
            s = s.substring(0, hash);
        }
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String strip(String url) {
        String s = url.trim().toLowerCase(Locale.ROOT).replaceFirst("^https?://", "");
        s = s.replaceFirst("^(www|m|web|mbasic)\\.", "");
        if (s.startsWith("fb.com/")) {
            s = "facebook.com/" + s.substring("fb.com/".length());
        }
        return s;
    }
}
