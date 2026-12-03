package vn.musicbox.llm;

import java.util.Optional;

import org.springframework.ai.chat.prompt.ChatOptions;

/**
 * Provider-specific part of the model adapter. Everything else (prompts, images, JSON parsing, errors)
 * lives in {@link SpringAiLlmGateway}. Add a provider: Spring AI starter + one implementation + LLM_PROVIDER.
 */
public interface LlmProvider {

    /** Model name, stored in {@code proposals.model}. */
    String model();

    /** What is missing to call the provider (e.g. API key), or empty when ready. */
    Optional<String> missingConfig();

    /** Per-call options that force a JSON response. */
    ChatOptions jsonOptions();
}
