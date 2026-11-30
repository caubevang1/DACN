package vn.musicbox.ingestion.worker;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import vn.musicbox.ingestion.geo.AddressNormalizer;
import vn.musicbox.ingestion.geo.GeoMath;
import vn.musicbox.ingestion.geo.Geocoder;
import vn.musicbox.ingestion.geo.Geocoder.GeoPoint;
import vn.musicbox.ingestion.worker.PipelineRepository.NewProposal;
import vn.musicbox.ingestion.worker.PipelineRepository.VenueRow;
import vn.musicbox.job.Job;
import vn.musicbox.job.JobFailedException;
import vn.musicbox.job.JobHandler;
import vn.musicbox.job.JobTypes;
import vn.musicbox.llm.LlmGateway;
import vn.musicbox.llm.LlmResults.AddressResult;
import vn.musicbox.llm.Prompts;

/**
 * Chuẩn hóa địa chỉ (quy tắc, ca khó nhờ mô hình) rồi tra tọa độ, kiểm tra nằm trong Hà Nội và khớp phường.
 * Kết quả là đề xuất ADDRESS chờ duyệt. Payload: {@code {"venueId": ...}}.
 */
@Component
@Profile("worker")
public class GeocodeVenueHandler implements JobHandler {

    public static final String RULES_VERSION = "address-rules-v1";
    /** Dưới mức này coi như tọa độ không đổi. */
    static final double SAME_PLACE_METERS = 30;
    /** Tọa độ mới lệch xa tọa độ đang có: có thể OpenStreetMap thiếu số nhà, người duyệt cần xem bản đồ kỹ. */
    static final double FAR_MOVE_METERS = 300;

    private static final Logger log = LoggerFactory.getLogger(GeocodeVenueHandler.class);

    private final PipelineRepository repo;
    private final Geocoder geocoder;
    private final LlmGateway llm;

    public GeocodeVenueHandler(PipelineRepository repo, Geocoder geocoder, LlmGateway llm) {
        this.repo = repo;
        this.geocoder = geocoder;
        this.llm = llm;
    }

    @Override
    public String type() {
        return JobTypes.GEOCODE_VENUE;
    }

    /** Nội dung đề xuất ADDRESS. {@code movedMeters} = -1 khi quán chưa có tọa độ. */
    public record AddressContent(String address, double lat, double lng, String ward, boolean wardMatched,
            boolean approximate, long movedMeters, String displayName, String previousAddress) {
    }

    @Override
    public void handle(Job job) {
        VenueRow venue = repo.venue(job.longParam("venueId"))
                .orElseThrow(() -> JobFailedException.permanent("Không tìm thấy quán"));
        if ("MERGED".equals(venue.status())) {
            throw JobFailedException.permanent("Quán đã được gộp vào quán khác");
        }
        String raw = venue.addressRaw() != null ? venue.addressRaw() : venue.addressNorm();
        if (raw == null || raw.isBlank()) {
            throw JobFailedException.permanent("Quán chưa có địa chỉ");
        }

        String address = AddressNormalizer.normalize(raw);
        String model = "nominatim";
        String prompt = RULES_VERSION;
        double confidence = 0.85;
        if (AddressNormalizer.isHard(address)) {
            try {
                AddressResult r = llm.normalizeAddress(venue.name(), raw, venue.ward());
                if (r != null && r.address() != null && !r.address().isBlank()) {
                    address = AddressNormalizer.normalize(r.address());
                    model = llm.model();
                    prompt = Prompts.NORMALIZE_ADDRESS;
                    confidence = PriceProposals.clamp(r.confidence()) * 0.85;
                }
            } catch (RuntimeException e) {
                log.warn("Không nhờ được mô hình chuẩn hóa địa chỉ quán #{}, dùng kết quả theo quy tắc: {}",
                        venue.id(), e.getMessage());
            }
        }

        boolean approximate = false;
        Optional<GeoPoint> found = geocoder.search(address);
        if (found.isEmpty()) {
            String street = AddressNormalizer.withoutHouseNumber(address);
            if (!street.equals(address)) {
                found = geocoder.search(street);
                approximate = found.isPresent();
            }
        }
        GeoPoint point = found.orElseThrow(
                () -> JobFailedException.permanent("Không tìm thấy tọa độ cho địa chỉ: " + raw));
        if (!GeoMath.inHanoi(point.lat(), point.lng())) {
            throw JobFailedException.permanent("Tọa độ tìm được nằm ngoài Hà Nội: " + point.displayName());
        }
        boolean wardMatched = AddressNormalizer.sameWard(venue.ward(), point.areas());
        if (!wardMatched) {
            confidence *= 0.7;
        }
        if (approximate) {
            confidence *= 0.7;
        }
        long moved = venue.lat() == null || venue.lng() == null ? -1
                : Math.round(GeoMath.meters(venue.lat(), venue.lng(), point.lat(), point.lng()));
        if (moved > FAR_MOVE_METERS) {
            confidence *= 0.7;
        }
        if (address.equals(venue.addressNorm()) && moved >= 0 && moved < SAME_PLACE_METERS) {
            return;     // không có gì mới
        }
        double lat = Math.round(point.lat() * 1e6) / 1e6;
        double lng = Math.round(point.lng() * 1e6) / 1e6;
        AddressContent content = new AddressContent(address, lat, lng, venue.ward(), wardMatched, approximate, moved,
                point.displayName(), venue.address());
        String hash = Hashes.sha256("address", String.valueOf(venue.id()), address, String.valueOf(lat),
                String.valueOf(lng));
        repo.insertProposal(new NewProposal(job.id(), null, venue.id(), "ADDRESS", venue.id(), content,
                PriceProposals.round(confidence), model, prompt, hash, venue.dataVersion()));
    }
}
