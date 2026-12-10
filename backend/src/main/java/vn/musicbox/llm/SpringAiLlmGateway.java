package vn.musicbox.llm;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeType;
import org.springframework.util.StringUtils;

import vn.musicbox.job.JobFailedException;
import vn.musicbox.llm.LlmResults.AddressResult;
import vn.musicbox.llm.LlmResults.DuplicateVerdict;
import vn.musicbox.llm.LlmResults.PostResult;
import vn.musicbox.llm.LlmResults.PriceListResult;
import vn.musicbox.llm.LlmResults.SearchIntentResult;

/**
 * Provider-neutral model adapter over Spring AI's {@link ChatModel}: text + image prompt, JSON output
 * parsed into the result records. Provider specifics (model name, config check, JSON mode) come from {@link LlmProvider}.
 * Calls ChatModel directly (not ChatClient) so post text is never parsed as a template.
 */
@Component
@Profile({ "api", "worker" })
public class SpringAiLlmGateway implements LlmGateway {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ObjectProvider<ChatModel> chatModel;
    private final LlmProvider provider;

    public SpringAiLlmGateway(ObjectProvider<ChatModel> chatModel, LlmProvider provider) {
        this.chatModel = chatModel;
        this.provider = provider;
    }

    @Override
    public String model() {
        return provider.model();
    }

    @Override
    public PriceListResult readPriceList(ImageInput image, VenueContext venue) {
        String text = Prompts.render(Prompts.EXTRACT_PRICE, Map.of(
                "venue", describe(venue),
                "roomTypes", roomTypes(venue),
                "postedAt", venue.postedAt() == null ? "không rõ" : venue.postedAt().format(DATE)));
        return call(text, List.of(image), PriceListResult.class);
    }

    @Override
    public PostResult readPost(String post, List<ImageInput> images, VenueContext venue) {
        String text = Prompts.render(Prompts.READ_POST, Map.of(
                "venue", describe(venue),
                "roomTypes", roomTypes(venue),
                "postedAt", venue.postedAt() == null ? "không rõ" : venue.postedAt().format(DATE),
                "post", post == null ? "" : post));
        return call(text, images, PostResult.class);
    }

    @Override
    public DuplicateVerdict judgeDuplicate(VenueBrief a, VenueBrief b, double distanceMeters) {
        String text = Prompts.render(Prompts.JUDGE_DUPLICATE, Map.of(
                "a", brief(a),
                "b", brief(b),
                "distance", distanceMeters < 0 ? "không rõ (một trong hai quán chưa có tọa độ)"
                        : Math.round(distanceMeters) + " m"));
        return call(text, List.of(), DuplicateVerdict.class);
    }

    @Override
    public AddressResult normalizeAddress(String venueName, String rawAddress, String ward) {
        String text = Prompts.render(Prompts.NORMALIZE_ADDRESS, Map.of(
                "venue", venueName,
                "address", rawAddress,
                "ward", StringUtils.hasText(ward) ? ward : "không rõ"));
        return call(text, List.of(), AddressResult.class);
    }

    @Override
    public SearchIntentResult parseSearch(String sentence, List<String> wards, LocalDateTime now) {
        String text = Prompts.render(Prompts.PARSE_SEARCH, Map.of(
                "now", now.format(DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy HH:mm", Locale.of("vi", "VN"))),
                "today", now.toLocalDate().toString(),
                "wards", String.join("; ", wards),
                "sentence", sentence));
        return call(text, List.of(), SearchIntentResult.class);
    }

    private <T> T call(String text, List<ImageInput> images, Class<T> type) {
        provider.missingConfig().ifPresent(missing -> {
            throw JobFailedException.permanent(missing);
        });
        ChatModel chat = chatModel.getIfAvailable();
        if (chat == null) {
            throw JobFailedException.permanent("Chưa bật mô hình chat (spring.ai.model.chat)");
        }
        BeanOutputConverter<T> converter = new BeanOutputConverter<>(type);
        List<Media> media = new ArrayList<>();
        for (ImageInput image : images) {
            media.add(Media.builder().mimeType(MimeType.valueOf(image.mimeType())).data(image.bytes()).build());
        }
        UserMessage message = UserMessage.builder().text(text + "\n\n" + converter.getFormat()).media(media).build();
        ChatResponse response = chat.call(new Prompt(message, provider.jsonOptions()));
        String out = response.getResult() == null ? null : response.getResult().getOutput().getText();
        if (!StringUtils.hasText(out)) {
            throw JobFailedException.retryable("Mô hình không trả nội dung", null);
        }
        try {
            return converter.convert(out);
        } catch (RuntimeException e) {
            throw JobFailedException.retryable("Mô hình trả JSON không đúng lược đồ: " + e.getMessage(), e);
        }
    }

    private static String describe(VenueContext v) {
        return v.address() == null ? v.name() : v.name() + " (" + v.address() + ")";
    }

    private static String roomTypes(VenueContext v) {
        return v.roomTypes().isEmpty() ? "chưa có dữ liệu" : String.join("; ", v.roomTypes());
    }

    private static String brief(VenueBrief v) {
        return "tên: " + v.name()
                + "; địa chỉ: " + (v.address() == null ? "không rõ" : v.address())
                + "; phường: " + (v.ward() == null ? "không rõ" : v.ward())
                + "; điện thoại: " + (v.phone() == null ? "không rõ" : v.phone())
                + "; chuỗi: " + (v.chain() == null ? "không thuộc chuỗi" : v.chain());
    }
}
