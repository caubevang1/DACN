package vn.musicbox.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import vn.musicbox.job.JobFailedException;
import vn.musicbox.llm.LlmGateway.ImageInput;
import vn.musicbox.llm.LlmGateway.VenueBrief;
import vn.musicbox.llm.LlmGateway.VenueContext;
import vn.musicbox.llm.LlmResults.DuplicateVerdict;
import vn.musicbox.llm.LlmResults.PriceListResult;

/** Provider-neutral gateway with a stub ChatModel and provider: no Spring context, no network. */
class SpringAiLlmGatewayTests {

    private static final ChatOptions JSON_MODE = ChatOptions.builder().model("stub-json").build();
    private static final VenueContext VENUE = new VenueContext("Quán Thử", "1 Phố Thử", List.of("Phòng nhỏ"),
            LocalDate.of(2026, 12, 5));

    private final AtomicReference<Prompt> sent = new AtomicReference<>();

    @Test
    void sendsImageAndSchemaThenParsesJson() {
        SpringAiLlmGateway gateway = gateway(stubProvider(null), """
                {"isPriceList": true, "confidence": 0.9, "effectiveFrom": "2026-12-01",
                 "roomTypes": [{"name": "Phòng nhỏ", "minCapacity": 2, "maxCapacity": 4}],
                 "rules": [{"roomType": "Phòng nhỏ", "days": [1, 2, 3, 4, 5], "start": "09:00", "end": "17:00",
                            "pricePerHour": 60000, "unitGuessed": false}],
                 "notes": null}""");

        PriceListResult result = gateway.readPriceList(new ImageInput(new byte[] { 1, 2, 3 }, "image/png"), VENUE);

        assertThat(result.isPriceList()).isTrue();
        assertThat(result.rules()).singleElement().satisfies(r -> assertThat(r.pricePerHour()).isEqualTo(60000));
        Prompt prompt = sent.get();
        assertThat(prompt.getOptions()).isSameAs(JSON_MODE);
        assertThat(prompt.getUserMessage().getMedia()).singleElement()
                .satisfies(m -> assertThat(m.getMimeType().toString()).isEqualTo("image/png"));
        assertThat(prompt.getUserMessage().getText()).contains("Quán Thử", "Phòng nhỏ", "05/12/2026", "\"$schema\"");
        assertThat(gateway.model()).isEqualTo("stub-model");
    }

    @Test
    void missingFieldsAreReadAsNull() {
        DuplicateVerdict verdict = gateway(stubProvider(null), "{\"reason\": \"không rõ\"}")
                .judgeDuplicate(brief("A"), brief("B"), 50);
        assertThat(verdict.same()).isNull();
        assertThat(sent.get().getUserMessage().getMedia()).isEmpty();
    }

    @Test
    void emptyOrInvalidOutputIsRetryable() {
        assertThatThrownBy(() -> gateway(stubProvider(null), "  ").judgeDuplicate(brief("A"), brief("B"), 50))
                .isInstanceOfSatisfying(JobFailedException.class, e -> assertThat(e.retryable()).isTrue());
        assertThatThrownBy(() -> gateway(stubProvider(null), "not json").judgeDuplicate(brief("A"), brief("B"), 50))
                .isInstanceOfSatisfying(JobFailedException.class, e -> assertThat(e.retryable()).isTrue());
    }

    @Test
    void unconfiguredProviderFailsPermanentlyWithoutCalling() {
        SpringAiLlmGateway gateway = gateway(stubProvider("Chưa cấu hình khóa"), "{}");
        assertThatThrownBy(() -> gateway.normalizeAddress("Quán", "12 Ng. 3", null))
                .isInstanceOfSatisfying(JobFailedException.class, e -> {
                    assertThat(e.retryable()).isFalse();
                    assertThat(e.getMessage()).isEqualTo("Chưa cấu hình khóa");
                });
        assertThat(sent.get()).isNull();
    }

    private SpringAiLlmGateway gateway(LlmProvider provider, String reply) {
        ChatModel chat = prompt -> {
            sent.set(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage(reply))));
        };
        var models = new StaticListableBeanFactory(Map.of("chatModel", chat)).getBeanProvider(ChatModel.class);
        return new SpringAiLlmGateway(models, provider);
    }

    private static LlmProvider stubProvider(String missing) {
        return new LlmProvider() {
            @Override
            public String model() {
                return "stub-model";
            }

            @Override
            public Optional<String> missingConfig() {
                return Optional.ofNullable(missing);
            }

            @Override
            public ChatOptions jsonOptions() {
                return JSON_MODE;
            }
        };
    }

    private static VenueBrief brief(String name) {
        return new VenueBrief(name, null, null, null, null);
    }
}
