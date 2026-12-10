package vn.musicbox.ingestion.apify;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Apify actor run synchronously (run-sync-get-dataset-items). The token goes in the Authorization header,
 * never in a URL, and error messages never include it.
 */
@Component
@Profile("worker")
public class ApifyHttpClient implements ApifyClient {

    private final String token;
    private final String actor;
    private final String pageActor;
    private final RestClient api;
    private final RestClient cdn;
    private final JsonMapper json;

    public ApifyHttpClient(@Value("${musicbox.apify.token:}") String token,
            @Value("${musicbox.apify.actor:apify~facebook-posts-scraper}") String actor,
            @Value("${musicbox.apify.page-actor:apify~facebook-pages-scraper}") String pageActor,
            @Value("${musicbox.apify.api-url:https://api.apify.com}") String apiUrl, JsonMapper json) {
        this.token = token == null ? "" : token.trim();
        this.actor = actor;
        this.pageActor = pageActor;
        this.json = json;
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        JdkClientHttpRequestFactory apiFactory = new JdkClientHttpRequestFactory(client);
        apiFactory.setReadTimeout(Duration.ofSeconds(310));      // the run itself is capped at 300 s
        this.api = RestClient.builder().requestFactory(apiFactory).baseUrl(apiUrl).build();
        JdkClientHttpRequestFactory cdnFactory = new JdkClientHttpRequestFactory(client);
        cdnFactory.setReadTimeout(Duration.ofSeconds(30));
        this.cdn = RestClient.builder().requestFactory(cdnFactory).build();
    }

    @Override
    public boolean configured() {
        return StringUtils.hasText(token);
    }

    @Override
    public List<Post> posts(String pageUrl, OffsetDateTime since, int limit) {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("startUrls", List.of(Map.of("url", pageUrl)));
        input.put("resultsLimit", limit);
        input.put("onlyPostsNewerThan", since.toLocalDate().toString());
        String raw = run(actor, input);
        List<Post> posts = parse(raw);
        if (posts.isEmpty()) {
            String error = pageError(raw);
            if (error != null) {
                throw new ApifyException(error, false);
            }
        }
        return posts;
    }

    @Override
    public String pageAvatarUrl(String pageUrl) {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("startUrls", List.of(Map.of("url", pageUrl)));
        String raw = run(pageActor, input);
        String error = pageError(raw);
        if (error != null) {
            throw new ApifyException(error, false);
        }
        return avatar(raw);
    }

    /** Profile picture of apify/facebook-pages-scraper output (about 200x200); null when the page has none. */
    String avatar(String raw) {
        JsonNode items = json.readTree(raw == null ? "[]" : raw);
        for (JsonNode item : items.isArray() ? items : List.<JsonNode>of()) {
            String url = text(item, "profilePictureUrl", "profilePic");
            if (url != null && url.startsWith("https://")) {
                return url;
            }
        }
        return null;
    }

    /** One synchronous actor run; HTTP failures become ApifyException (the token never appears in messages). */
    private String run(String actorId, Map<String, Object> input) {
        try {
            return api.post()
                    .uri("/v2/acts/{actor}/run-sync-get-dataset-items?timeout=300", actorId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(input))
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            if (status == 401 || status == 403) {
                throw new ApifyException("APIFY_TOKEN không hợp lệ hoặc hết hạn (HTTP " + status + ")", false);
            }
            if (status == 402) {
                throw new ApifyException("Tài khoản Apify đã hết hạn mức (HTTP 402)", false);
            }
            if (status == 404) {
                throw new ApifyException("Không tìm thấy actor Apify " + actorId, false);
            }
            throw new ApifyException("Apify trả lỗi HTTP " + status, true);
        } catch (ResourceAccessException e) {
            throw new ApifyException("Không gọi được Apify (mạng hoặc quá thời gian)", true);
        } catch (RestClientException e) {
            throw new ApifyException("Gọi Apify lỗi: " + e.getClass().getSimpleName(), true);
        }
    }

    /**
     * The page could not be read at all (private, age-restricted, login wall, not found): the URL must be fixed.
     * "no_items" only means no posts in the window.
     */
    String pageError(String raw) {
        JsonNode items = json.readTree(raw == null ? "[]" : raw);
        for (JsonNode item : items.isArray() ? items : List.<JsonNode>of()) {
            String code = text(item, "error");
            if (code == null || code.equals("no_items")) {
                continue;
            }
            String desc = text(item, "errorDescription");
            if (desc != null) {
                desc = desc.strip().replaceAll("[.\\s]+$", "");
            }
            // the page itself hides posts from visitors who are not logged in (age limit, audience setting)
            String hint = code.equals("age_restricted") || code.equals("not_available")
                    ? " Trang chỉ hiện cho người đã đăng nhập Facebook nên không thu thập tự động được;"
                            + " hãy nhập bài ở trang Nguồn và tải ảnh đại diện trong trang sửa quán."
                    : " Kiểm tra lại đường dẫn fanpage trong trang sửa quán.";
            return "Apify không đọc được fanpage (" + code + ")"
                    + (desc == null ? "." : ": " + (desc.length() > 160 ? desc.substring(0, 160) + "…" : desc) + ".")
                    + hint;
        }
        return null;
    }

    /** Dataset items of apify/facebook-posts-scraper; unknown or broken items are skipped. */
    List<Post> parse(String raw) {
        JsonNode items = json.readTree(raw == null ? "[]" : raw);
        List<Post> posts = new ArrayList<>();
        if (!items.isArray()) {
            return posts;
        }
        for (JsonNode item : items) {
            if (item.has("error")) {
                continue;               // reported by pageError when nothing else came back
            }
            String url = text(item, "url", "postUrl", "topLevelUrl");
            String id = text(item, "postId", "id", "feedbackId");
            if (id == null) {
                id = url;
            }
            OffsetDateTime posted = time(item);
            if (id == null || posted == null) {
                continue;
            }
            List<String> images = new ArrayList<>();
            for (JsonNode m : item.path("media")) {
                String type = m.path("__typename").asString("");
                if (type.equalsIgnoreCase("Video")) {
                    continue;
                }
                String img = text(m.path("photo_image"), "uri");
                if (img == null) {
                    img = text(m.path("image"), "uri");
                }
                if (img == null) {
                    img = text(m, "thumbnail");
                }
                if (img != null && img.startsWith("https://")) {
                    images.add(img);
                }
            }
            posts.add(new Post(id, url, text(item, "text", "message"), posted, List.copyOf(images)));
        }
        return posts;
    }

    private static OffsetDateTime time(JsonNode item) {
        String iso = text(item, "time", "date");
        if (iso != null) {
            try {
                return OffsetDateTime.parse(iso);
            } catch (DateTimeParseException e) {
                try {
                    return Instant.parse(iso).atOffset(ZoneOffset.UTC);
                } catch (DateTimeParseException ignored) {
                    // fall through to the epoch field
                }
            }
        }
        JsonNode ts = item.path("timestamp");
        return ts.isNumber() ? Instant.ofEpochSecond(ts.asLong()).atOffset(ZoneOffset.UTC) : null;
    }

    private static String text(JsonNode node, String... names) {
        for (String n : names) {
            JsonNode v = node.path(n);
            if (v.isString() && !v.asString().isBlank()) {
                return v.asString();
            }
            if (v.isNumber()) {
                return v.asString();
            }
        }
        return null;
    }

    @Override
    public byte[] download(String url, int maxBytes) {
        try {
            URI uri = URI.create(url);
            if (!"https".equals(uri.getScheme())) {
                return null;
            }
            return cdn.get().uri(uri).exchange((req, res) -> {
                if (!res.getStatusCode().is2xxSuccessful()) {
                    return null;
                }
                try (InputStream in = res.getBody()) {
                    byte[] bytes = in.readNBytes(maxBytes + 1);
                    return bytes.length > maxBytes ? null : bytes;
                }
            });
        } catch (RestClientException | IllegalArgumentException e) {
            return null;
        }
    }

    /** For tests of parsing without HTTP. */
    static ApifyHttpClient forParsing(JsonMapper json) {
        return new ApifyHttpClient("", "a~b", "a~c", "https://api.apify.invalid", json);
    }
}
