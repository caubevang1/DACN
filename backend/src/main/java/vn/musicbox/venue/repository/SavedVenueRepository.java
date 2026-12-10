package vn.musicbox.venue.repository;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Venues users saved with the heart button. */
@Repository
public class SavedVenueRepository {

    private final JdbcClient jdbc;

    public SavedVenueRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Long> venueIds(long userId) {
        return jdbc.sql("SELECT venue_id FROM saved_venues WHERE user_id = ? ORDER BY created_at DESC")
                .param(userId).query(Long.class).list();
    }

    /** Saves an active venue; false when there is no such venue. Saving twice is a no-op. */
    public boolean save(long userId, long venueId) {
        return jdbc.sql("""
                INSERT INTO saved_venues (user_id, venue_id)
                SELECT ?, id FROM venues WHERE id = ? AND status = 'ACTIVE'
                ON CONFLICT DO NOTHING
                """).params(userId, venueId).update() > 0
                || jdbc.sql("SELECT EXISTS (SELECT 1 FROM saved_venues WHERE user_id = ? AND venue_id = ?)")
                        .params(userId, venueId).query(Boolean.class).single();
    }

    public void remove(long userId, long venueId) {
        jdbc.sql("DELETE FROM saved_venues WHERE user_id = ? AND venue_id = ?").params(userId, venueId).update();
    }
}
