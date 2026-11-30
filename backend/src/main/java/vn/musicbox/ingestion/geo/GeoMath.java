package vn.musicbox.ingestion.geo;

import vn.musicbox.venue.dto.AdminVenueDtos;

/** Tính khoảng cách và kiểm tra tọa độ thuộc khung Hà Nội. */
public final class GeoMath {

    private static final double EARTH_RADIUS_M = 6_371_008.8;

    private GeoMath() {
    }

    public static double meters(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    public static boolean inHanoi(double lat, double lng) {
        return lat >= AdminVenueDtos.LAT_MIN && lat <= AdminVenueDtos.LAT_MAX
                && lng >= AdminVenueDtos.LNG_MIN && lng <= AdminVenueDtos.LNG_MAX;
    }
}
