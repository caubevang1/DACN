package vn.musicbox.venue.dto;

import java.util.List;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import vn.musicbox.venue.dto.VenueDtos.AvatarView;

/** Venue admin page types. */
public final class AdminVenueDtos {

    private AdminVenueDtos() {
    }

    /** Bounding box of Hanoi (post-2008), catches swapped lat/lng. */
    public static final double LAT_MIN = 20.5;
    public static final double LAT_MAX = 21.4;
    public static final double LNG_MIN = 105.2;
    public static final double LNG_MAX = 106.1;

    public record AdminVenueRow(long id, String slug, String name, String address, String ward, String status,
            String chain, boolean hasLocation, String ownerEmail, String ownerName, int dataVersion,
            String avatarUrl) {
    }

    /** List filters; {@code q} matches the name, slug, address or chain. */
    public record AdminVenueFilter(String q, String status, String ward, boolean missingLocation, boolean hasOwner) {
    }

    /** Counts over every venue that is not merged, regardless of the filters. */
    public record VenueStats(long all, long active, long missingLocation, long withOwner) {
    }

    /** {@code missingLocation}: venues (not merged) still without coordinates, regardless of the filters. */
    public record AdminVenuePage(List<AdminVenueRow> items, long total, int page, int size, long missingLocation,
            VenueStats stats) {
    }

    public record ChainOption(String slug, String name) {
    }

    /** Create/edit form, also used to validate CSV rows. {@code dataVersion} is required on edit: a mismatch means someone else saved first. */
    public record VenueForm(
            @NotBlank(message = "Vui lòng nhập tên quán")
            @Size(max = 200, message = "Tên quán tối đa 200 ký tự")
            String name,

            @Size(max = 300, message = "Địa chỉ tối đa 300 ký tự")
            String address,

            @Size(max = 100, message = "Tên phường tối đa 100 ký tự")
            String ward,

            Double lat,
            Double lng,

            @Size(max = 30, message = "Số điện thoại không hợp lệ")
            String phone,

            @Pattern(regexp = "ACTIVE|HIDDEN|CLOSED", message = "Trạng thái không hợp lệ")
            String status,

            @Size(max = 100)
            String chainSlug,

            @Size(max = 500, message = "Đường dẫn quá dài")
            @Pattern(regexp = "^$|^https://\\S+$", message = "Fanpage phải là đường dẫn bắt đầu bằng https://")
            String fanpageUrl,

            @Min(value = 30, message = "Thời gian đặt tối thiểu từ 30 phút")
            @Max(value = 600, message = "Thời gian đặt tối thiểu tối đa 600 phút")
            Integer minBookingMinutes,

            Integer dataVersion) {

        @AssertTrue(message = "Cần nhập cả vĩ độ và kinh độ")
        public boolean isCoordinatesPaired() {
            return (lat == null) == (lng == null);
        }

        @AssertTrue(message = "Tọa độ nằm ngoài Hà Nội (kiểm tra lại thứ tự vĩ độ, kinh độ)")
        public boolean isCoordinatesInHanoi() {
            if (lat == null || lng == null) {
                return true;
            }
            return lat >= LAT_MIN && lat <= LAT_MAX && lng >= LNG_MIN && lng <= LNG_MAX;
        }

        @AssertTrue(message = "Số điện thoại không hợp lệ")
        public boolean isPhoneValid() {
            return phone == null || phone.isBlank() || phone.replaceAll("[\\s.]", "").matches("^(0|\\+84)[0-9]{9,10}$");
        }

        @AssertTrue(message = "Thời gian đặt tối thiểu phải là bội số của 30 phút")
        public boolean isMinBookingStep() {
            return minBookingMinutes == null || minBookingMinutes % 30 == 0;
        }
    }

    public record VenueEditView(long id, String slug, String name, String address, String ward, Double lat,
            Double lng, String phone, String status, String chainSlug, String fanpageUrl, int minBookingMinutes,
            int dataVersion, String ownerEmail, AvatarView avatar) {
    }

    public record ImportReport(boolean dryRun, int total, List<CreatedRow> created, List<SkippedRow> skipped,
            List<RowError> errors) {
    }

    public record CreatedRow(long line, String name, String slug, String address, String ward, String chain,
            boolean newChain, boolean hasLocation) {
    }

    public record SkippedRow(long line, String name, String reason) {
    }

    /** A row left out of the import; name, address and ward as written in the file, to find it again. */
    public record RowError(long line, String name, String address, String ward, String message) {
    }
}
