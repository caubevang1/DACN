package vn.musicbox.venue.repository;

import java.time.LocalTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.musicbox.venue.dto.HourRange;

/** A venue's weekly opening hours, read and replaced as a whole. Callers bump {@code data_version}. */
@Repository
public class OpeningHoursRepository {

    private final JdbcClient jdbc;

    public OpeningHoursRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<HourRange> list(long venueId) {
        return jdbc.sql("""
                SELECT weekday, to_char(open_time, 'HH24:MI') AS open, to_char(close_time, 'HH24:MI') AS close
                FROM opening_hours WHERE venue_id = ? ORDER BY weekday, open_time
                """)
                .param(venueId)
                .query((rs, i) -> new HourRange(rs.getInt("weekday"), rs.getString("open"), rs.getString("close")))
                .list();
    }

    public void replace(long venueId, List<HourRange> hours) {
        jdbc.sql("DELETE FROM opening_hours WHERE venue_id = ?").param(venueId).update();
        for (HourRange h : hours) {
            jdbc.sql("INSERT INTO opening_hours (venue_id, weekday, open_time, close_time) VALUES (?, ?, ?, ?)")
                    .params(venueId, h.weekday(), LocalTime.parse(h.open()), LocalTime.parse(h.close())).update();
        }
    }
}
