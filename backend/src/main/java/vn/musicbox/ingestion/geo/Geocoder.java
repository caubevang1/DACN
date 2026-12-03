package vn.musicbox.ingestion.geo;

import java.util.List;
import java.util.Optional;

/** Address to coordinates. Nominatim (OpenStreetMap) in production, a fake in tests. */
public interface Geocoder {

    Optional<GeoPoint> search(String address);

    /** {@code areas}: ward/district names in the result, compared with the venue's ward. */
    record GeoPoint(double lat, double lng, String displayName, List<String> areas) {
    }
}
