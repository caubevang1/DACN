package vn.musicbox.job;

/** Tên các loại tác vụ (cột jobs.type). */
public final class JobTypes {

    public static final String EXTRACT_PRICE = "extract_price";
    public static final String READ_POST = "read_post";
    public static final String GEOCODE_VENUE = "geocode_venue";
    public static final String SCAN_DUPLICATES = "scan_duplicates";

    private JobTypes() {
    }
}
