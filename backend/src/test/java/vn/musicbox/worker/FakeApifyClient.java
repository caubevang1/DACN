package vn.musicbox.worker;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import vn.musicbox.ingestion.apify.ApifyClient;

/** Fake Apify: each test sets the posts (or an error) and the image bytes per URL; calls are recorded. */
public class FakeApifyClient implements ApifyClient {

    public boolean configured = true;
    public List<Post> posts = List.of();
    public RuntimeException error;
    /** Avatar URL per page URL (absent = the page has none). */
    public final Map<String, String> avatars = new HashMap<>();
    public final Map<String, byte[]> images = new HashMap<>();
    public final List<String> calls = new ArrayList<>();

    public void reset() {
        configured = true;
        posts = List.of();
        error = null;
        images.clear();
        avatars.clear();
        calls.clear();
    }

    @Override
    public boolean configured() {
        return configured;
    }

    @Override
    public List<Post> posts(String pageUrl, OffsetDateTime since, int limit) {
        calls.add(pageUrl + "|" + since.toLocalDate());
        if (error != null) {
            throw error;
        }
        return posts;
    }

    @Override
    public String pageAvatarUrl(String pageUrl) {
        calls.add("avatar|" + pageUrl);
        if (error != null) {
            throw error;
        }
        return avatars.get(pageUrl);
    }

    @Override
    public byte[] download(String url, int maxBytes) {
        return images.get(url);
    }
}
