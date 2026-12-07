package vn.musicbox.llm.provider;

import java.util.Optional;

import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import vn.musicbox.llm.LlmProvider;

/** Google Gemini via spring-ai-starter-model-google-genai (LLM_PROVIDER=google-genai, the default). */
@Component
@Profile({ "api", "worker" })
@ConditionalOnProperty(name = "musicbox.llm.provider", havingValue = "google-genai", matchIfMissing = true)
public class GeminiProvider implements LlmProvider {

    private final String model;
    private final String apiKey;

    public GeminiProvider(@Value("${spring.ai.google.genai.chat.model:}") String model,
            @Value("${spring.ai.google.genai.api-key:}") String apiKey) {
        this.model = model;
        this.apiKey = apiKey;
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public Optional<String> missingConfig() {
        return StringUtils.hasText(apiKey) ? Optional.empty() : Optional.of("Chưa cấu hình GEMINI_API_KEY");
    }

    @Override
    public ChatOptions jsonOptions() {
        return GoogleGenAiChatOptions.builder().responseMimeType("application/json").build();
    }
}
