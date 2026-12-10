package vn.musicbox.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.google.genai.autoconfigure.chat.GoogleGenAiChatAutoConfiguration;
import org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import vn.musicbox.llm.provider.GeminiLazyClient;

/** The other integration tests replace the model, so only this one sees the real client's configuration. */
class GeminiLazyClientTests {

    private final ApplicationContextRunner app = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ToolCallingAutoConfiguration.class,
                    GoogleGenAiChatAutoConfiguration.class))
            .withPropertyValues("spring.ai.google.genai.chat.model=gemini-test");

    @Test
    void theApplicationStartsWithoutAnApiKey() {
        app.withPropertyValues("spring.ai.google.genai.api-key=").run(c -> assertThat(c).hasFailed());
        app.withUserConfiguration(GeminiLazyClient.class).withPropertyValues("spring.ai.google.genai.api-key=")
                .run(c -> {
                    assertThat(c).hasNotFailed();
                    assertThatThrownBy(() -> c.getBean(ChatModel.class)).hasStackTraceContaining("api-key");
                });
    }

    @Test
    void theModelIsCreatedWhenFirstUsed() {
        app.withUserConfiguration(GeminiLazyClient.class).withPropertyValues("spring.ai.google.genai.api-key=test")
                .run(c -> assertThat(c).hasSingleBean(ChatModel.class)
                        .getBean(ChatModel.class).isNotNull());
    }
}
