package vn.musicbox.venue.repository;

import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Venue avatar keys: {@code venues.avatar_key} (uploaded by an admin or the owner) and
 * {@code venue_pages.avatar_key} (fanpage profile picture, written by the worker). The upload wins.
 */
@Repository
public class VenueAvatarRepository {

    /** SQL expression of the shown key; needs {@code venues v} and {@code LEFT JOIN venue_pages vp}. */
    public static final String SHOWN_KEY = "coalesce(v.avatar_key, vp.avatar_key)";

    public record Keys(String uploaded, String fanpage) {

        public String shown() {
            return uploaded != null ? uploaded : fanpage;
        }
    }

    private final JdbcClient jdbc;

    public VenueAvatarRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Empty when the venue does not exist or was merged. */
    public Optional<Keys> find(long venueId) {
        return jdbc.sql("""
                SELECT v.avatar_key AS uploaded, vp.avatar_key AS fanpage
                FROM venues v LEFT JOIN venue_pages vp ON vp.venue_id = v.id
                WHERE v.id = ? AND v.status <> 'MERGED'
                """)
                .param(venueId)
                .query((rs, i) -> new Keys(rs.getString("uploaded"), rs.getString("fanpage")))
                .optional();
    }

    /** Sets (or clears, with null) the uploaded avatar and returns the key it replaced. */
    public String setUploaded(long venueId, String key) {
        String old = jdbc.sql("SELECT avatar_key FROM venues WHERE id = ? FOR UPDATE").param(venueId)
                .query(String.class).optional().orElse(null);
        jdbc.sql("UPDATE venues SET avatar_key = ? WHERE id = ?").params(key, venueId).update();
        return old;
    }
}
