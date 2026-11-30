package vn.musicbox.llm;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.core.io.ClassPathResource;

/**
 * Prompt có phiên bản, lưu ở {@code resources/prompts/<tên>.txt}. Đổi nội dung prompt thì tạo tệp phiên bản mới
 * (v2...) và đổi hằng số: phiên bản được ghi vào từng đề xuất ({@code proposals.prompt_version}),
 * và chỉ mục chống trùng tính theo phiên bản nên chạy lại với prompt mới vẫn sinh được đề xuất mới.
 * Chỗ cần điền viết dạng {@code {{tên}}}.
 */
public final class Prompts {

    public static final String EXTRACT_PRICE = "extract-price-v1";
    public static final String READ_POST = "read-post-v1";
    public static final String JUDGE_DUPLICATE = "judge-duplicate-v1";
    public static final String NORMALIZE_ADDRESS = "normalize-address-v1";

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
