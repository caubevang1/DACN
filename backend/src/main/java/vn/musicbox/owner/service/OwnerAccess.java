package vn.musicbox.owner.service;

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
}
