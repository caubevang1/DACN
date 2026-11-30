package vn.musicbox.ingestion.geo;

import java.util.List;
import java.util.Optional;

/** Tra tọa độ từ địa chỉ. Bản thật là Nominatim (OpenStreetMap); test thay bằng bản giả. */
public interface Geocoder {

    Optional<GeoPoint> search(String address);

    /** {@code areas}: tên phường, quận, khu vực trong kết quả, để so với phường của quán. */
    record GeoPoint(double lat, double lng, String displayName, List<String> areas) {
    }
}
