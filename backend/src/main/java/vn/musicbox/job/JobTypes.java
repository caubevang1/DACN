package vn.musicbox.job;

/** Job type names (jobs.type). */
public final class JobTypes {

    public static final String EXTRACT_PRICE = "extract_price";
    public static final String READ_POST = "read_post";
    public static final String GEOCODE_VENUE = "geocode_venue";
    public static final String SCAN_DUPLICATES = "scan_duplicates";
    /** Delivers a notification on every channel (email, Web Push, Telegram). */
    public static final String SEND_NOTIFICATION = "send_notification";
    /** Email only; kept for jobs queued before send_notification existed. */
    public static final String OWNER_FOLLOW_UP = "owner_follow_up";
    /** Every minute: expire unconfirmed bookings, complete finished ones, remind owners. */
    public static final String BOOKING_TICK = "booking_tick";
    /** Collects new posts of one fanpage (Apify), then read_post for each. */
    public static final String CRAWL = "crawl";
    /** Creates a one-time password reset link and emails it (the raw token only exists in the email). */
    public static final String SEND_PASSWORD_RESET = "send_password_reset";
    /** Stores the profile picture of one fanpage as the venue avatar (Apify pages actor). */
    public static final String PAGE_AVATAR = "page_avatar";

    private JobTypes() {
    }
}
