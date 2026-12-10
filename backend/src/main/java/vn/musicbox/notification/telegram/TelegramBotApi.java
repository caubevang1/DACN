package vn.musicbox.notification.telegram;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Telegram Bot API over HTTPS. The token is part of every URL, so errors are rethrown with it masked:
 * it must never reach logs or the jobs table.
 */
@Component
@Profile("worker")
public class TelegramBotApi implements TelegramApi {

    private final String token;
    private final RestClient http;
    private final JsonMapper json;

    public TelegramBotApi(@Value("${musicbox.telegram.bot-token:}") String token,
            @Value("${musicbox.telegram.api-url:https://api.telegram.org}") String apiUrl,
            @Value("${musicbox.telegram.poll-timeout:25s}") Duration pollTimeout, JsonMapper json) {
        this.token = token == null ? "" : token.trim();
        this.json = json;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        factory.setReadTimeout(pollTimeout.plusSeconds(15));
        this.http = RestClient.builder().requestFactory(factory).baseUrl(apiUrl + "/bot" + this.token).build();
    }

    @Override
    public boolean configured() {
        return StringUtils.hasText(token);
    }

    @Override
    public void sendMessage(long chatId, String text) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("chat_id", chatId);
        body.put("text", text);
        body.put("link_preview_options", Map.of("is_disabled", true));
        call("sendMessage", body);
    }

    @Override
    public List<Update> getUpdates(long offset, int timeoutSeconds) {
        JsonNode result = call("getUpdates", Map.of("offset", offset, "timeout", timeoutSeconds,
                "allowed_updates", List.of("message")));
        List<Update> updates = new ArrayList<>();
        for (JsonNode u : result) {
            JsonNode message = u.path("message");
            updates.add(new Update(u.path("update_id").asLong(), message.path("chat").path("id").asLong(),
                    message.path("from").path("username").asString(null), message.path("text").asString("")));
        }
        return updates;
    }

    private JsonNode call(String method, Map<String, ?> body) {
        String raw;
        try {
            raw = http.post().uri("/" + method).contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(body))
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException e) {
            throw new IllegalStateException("Telegram " + method + " lỗi: " + mask(e.getMessage()));
        }
        JsonNode node = json.readTree(raw == null ? "{}" : raw);
        if (!node.path("ok").asBoolean(false)) {
            throw new IllegalStateException("Telegram " + method + " lỗi: " + mask(node.path("description").asString("")));
        }
        return node.path("result");
    }

    private String mask(String text) {
        return text == null || token.isEmpty() ? text : text.replace(token, "***");
    }
}
