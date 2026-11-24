package vn.musicbox.venue.dto;

import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Tham số tìm quán (GET /api/venues). Mọi tham số đều không bắt buộc.
 * Khung giờ: {@code date} + {@code from}/{@code to}; {@code to <= from} nghĩa là sang ngày hôm sau.
 */
public record VenueSearchParams(
        @Size(max = 100, message = "Từ khóa tối đa 100 ký tự")
        String q,

        @DecimalMin(value = "-90", message = "Vĩ độ không hợp lệ") @DecimalMax(value = "90", message = "Vĩ độ không hợp lệ")
        Double lat,

        @DecimalMin(value = "-180", message = "Kinh độ không hợp lệ") @DecimalMax(value = "180", message = "Kinh độ không hợp lệ")
        Double lng,

        @DecimalMin(value = "0.1", message = "Bán kính tối thiểu 0,1 km") @DecimalMax(value = "20", message = "Bán kính tối đa 20 km")
        Double radiusKm,

        @Size(max = 100)
        String ward,

        @Min(value = 1, message = "Số người tối thiểu là 1") @Max(value = 50, message = "Số người tối đa là 50")
        Integer people,

        @Min(value = 0, message = "Giá không hợp lệ")
        Integer minPrice,

        @Min(value = 0, message = "Giá không hợp lệ")
        Integer maxPrice,

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate date,

        @DateTimeFormat(pattern = "HH:mm")
        LocalTime from,

        @DateTimeFormat(pattern = "HH:mm")
        LocalTime to,

        Boolean openNow,

        @Pattern(regexp = "relevance|distance|price|name", message = "Cách sắp xếp không hợp lệ")
        String sort,

        @Min(value = 0, message = "Trang không hợp lệ")
        Integer page,

        @Min(value = 1, message = "Số dòng tối thiểu là 1") @Max(value = 200, message = "Số dòng tối đa là 200")
        Integer size) {

    public static final double DEFAULT_RADIUS_KM = 3;

    public boolean hasPoint() {
        return lat != null && lng != null;
    }

    public boolean hasTimeWindow() {
        return from != null && to != null;
    }

    @AssertTrue(message = "Cần nhập cả vĩ độ và kinh độ")
    public boolean isPointComplete() {
        return (lat == null) == (lng == null);
    }

    @AssertTrue(message = "Cần nhập cả giờ bắt đầu và giờ kết thúc")
    public boolean isTimeWindowComplete() {
        return (from == null) == (to == null);
    }

    @AssertTrue(message = "Giá thấp nhất phải nhỏ hơn hoặc bằng giá cao nhất")
    public boolean isPriceRangeValid() {
        return minPrice == null || maxPrice == null || minPrice <= maxPrice;
    }

    @AssertTrue(message = "Sắp xếp theo khoảng cách cần vị trí")
    public boolean isSortValid() {
        return !"distance".equals(sort) || hasPoint();
    }

    public int pageOrDefault() {
        return page == null ? 0 : page;
    }

    public int sizeOrDefault() {
        return size == null ? 50 : size;
    }

    public double radiusOrDefault() {
        return radiusKm == null ? DEFAULT_RADIUS_KM : radiusKm;
    }
}
