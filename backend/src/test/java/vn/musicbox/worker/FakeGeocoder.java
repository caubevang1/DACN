package vn.musicbox.worker;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import vn.musicbox.ingestion.geo.Geocoder;

/** Geocoder giả: trả kết quả theo hàm test đặt, ghi lại địa chỉ đã tra. */
public class FakeGeocoder implements Geocoder {

    public Function<String, Optional<GeoPoint>> answer = q -> Optional.empty();
    public final List<String> queries = new ArrayList<>();

    @Override
    public Optional<GeoPoint> search(String address) {
        queries.add(address);
        return answer.apply(address);
    }
}
