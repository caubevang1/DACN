package vn.musicbox.llm;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.core.io.ClassPathResource;

/**
 * Versioned prompts in {@code resources/prompts/<name>.txt}. Changing a prompt means a new file (v2...) and constant:
 * the version is stored per proposal ({@code proposals.prompt_version}) and is part of the dedup key,
 * so a new prompt can produce new proposals. Placeholders are {@code {{name}}}.
 */
public final class Prompts {

    public static final String EXTRACT_PRICE = "extract-price-v1";
    public static final String READ_POST = "read-post-v2";
    public static final String JUDGE_DUPLICATE = "judge-duplicate-v1";
    public static final String NORMALIZE_ADDRESS = "normalize-address-v1";
    public static final String PARSE_SEARCH = "parse-search-v1";

    private static final Map<String, String> CACHE = new ConcurrentHashMap<>();

    private Prompts() {
    }

    public static String render(String version, Map<String, String> values) {
        String text = CACHE.computeIfAbsent(version, Prompts::load);
        for (Map.Entry<String, String> e : values.entrySet()) {
            text = text.replace("{{" + e.getKey() + "}}", e.getValue() == null ? "(không rõ)" : e.getValue());
        }
        return text;
    }

    private static String load(String version) {
        try {
            return new ClassPathResource("prompts/" + version + ".txt").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Không đọc được prompt " + version, e);
        }
    }
}
