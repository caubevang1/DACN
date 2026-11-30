package vn.musicbox.ingestion.geo;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vn.musicbox.venue.dto.AdminVenueDtos;

/**
 * Tra tọa độ bằng Nominatim, giới hạn trong khung Hà Nội. Tuân thủ chính sách dùng dịch vụ công cộng:
 * tối đa một yêu cầu mỗi giây, User-Agent nhận diện ứng dụng (musicbox.geocoding.user-agent).
 */
@Component
@Profile("worker")
public class NominatimGeocoder implements Geocoder {

    private static final long MIN_INTERVAL_MS = 1_100;
    private static final List<String> AREA_FIELDS = List.of("quarter", "suburb", "neighbourhood", "city_district",
            "village", "town", "county");

    private final RestClient http;
    private final JsonMapper json;
    private long lastCall;

    public NominatimGeocoder(@Value("${musicbox.geocoding.base-url}") String baseUrl,
            @Value("${musicbox.geocoding.user-agent}") String userAgent, JsonMapper json) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.http = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.USER_AGENT, userAgent)
                .defaultHeader(HttpHeaders.ACCEPT_LANGUAGE, "vi")
                .build();
        this.json = json;
    }

    @Override
    public synchronized Optional<GeoPoint> search(String address) {
        throttle();
        String viewbox = AdminVenueDtos.LNG_MIN + "," + AdminVenueDtos.LAT_MAX + "," + AdminVenueDtos.LNG_MAX + ","
                + AdminVenueDtos.LAT_MIN;
        String body = http.get()
                .uri(b -> b.path("/search")
                        .queryParam("q", address)
                        .queryParam("format", "jsonv2")
                        .queryParam("addressdetails", 1)
                        .queryParam("limit", 1)
                        .queryParam("countrycodes", "vn")
                        .queryParam("viewbox", viewbox)
                        .queryParam("bounded", 1)
                        .build())
                .retrieve()
                .body(String.class);
        JsonNode results = json.readTree(body == null ? "[]" : body);
        if (!results.isArray() || results.isEmpty()) {
            return Optional.empty();
        }
        JsonNode first = results.get(0);
        List<String> areas = new ArrayList<>();
        JsonNode addr = first.path("address");
        for (String field : AREA_FIELDS) {
            if (addr.hasNonNull(field)) {
                areas.add(addr.get(field).asString());
            }
        }
        return Optional.of(new GeoPoint(Double.parseDouble(first.get("lat").asString()),
                Double.parseDouble(first.get("lon").asString()), first.path("display_name").asString(), areas));
    }

    private void throttle() {
        long wait = lastCall + MIN_INTERVAL_MS - System.currentTimeMillis();
        if (wait > 0) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        lastCall = System.currentTimeMillis();
    }
}
