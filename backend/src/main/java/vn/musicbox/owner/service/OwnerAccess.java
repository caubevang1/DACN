package vn.musicbox.owner.service;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.musicbox.shared.security.CurrentUser;

/** Owner check: the user owns a venue when {@code venues.owner_id} points to them. Use as {@code @PreAuthorize("@ownerAccess.isOwner(#venueId)")}. */
@Service("ownerAccess")
@Transactional(readOnly = true)
public class OwnerAccess {

    private final JdbcClient jdbc;

    public OwnerAccess(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Whether the current user owns this venue. */
    public boolean isOwner(long venueId) {
        return isOwner(CurrentUser.id(), venueId);
    }

    public boolean isOwner(long userId, long venueId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM venues WHERE id = ? AND owner_id = ?)")
                .params(venueId, userId).query(Boolean.class).single();
    }

    public boolean ownsAnyVenue(long userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM venues WHERE owner_id = ? AND status <> 'MERGED')")
                .param(userId).query(Boolean.class).single();
    }

    public List<OwnedVenue> venuesOf(long userId) {
        return jdbc.sql("""
                SELECT v.id, v.name, v.slug, v.status,
                       (SELECT count(*) FROM proposals p WHERE p.venue_id = v.id AND p.status = 'AWAITING_OWNER') AS awaiting
                FROM venues v
                WHERE v.owner_id = ? AND v.status <> 'MERGED'
                ORDER BY v.name
                """)
                .param(userId)
                .query(OwnedVenue.class)
                .list();
    }

    /** {@code awaiting}: changes from the owner's posts waiting for confirmation. */
    public record OwnedVenue(long id, String name, String slug, String status, long awaiting) {
    }
}
