package vn.musicbox.job;

/** Job type names (jobs.type). */
public final class JobTypes {

    public static final String EXTRACT_PRICE = "extract_price";
    public static final String READ_POST = "read_post";
    public static final String GEOCODE_VENUE = "geocode_venue";
    public static final String SCAN_DUPLICATES = "scan_duplicates";
    public static final String SEND_EMAIL = "send_email";
    public static final String OWNER_FOLLOW_UP = "owner_follow_up";

    private JobTypes() {
    }
}
