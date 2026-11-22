package vn.musicbox.owner.service;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.musicbox.shared.security.CurrentUser;

/**
 * Quyền chủ quán: người dùng là chủ của quán khi {@code venues.owner_id} trỏ tới họ.
 * Dùng trong controller: {@code @PreAuthorize("@ownerAccess.isOwner(#venueId)")}.
 */
@Service("ownerAccess")
@Transactional(readOnly = true)
public class OwnerAccess {

    private final JdbcClient jdbc;

    public OwnerAccess(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Người dùng đang đăng nhập có phải chủ của quán này không. */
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
                SELECT id, name, slug, status FROM venues
                WHERE owner_id = ? AND status <> 'MERGED'
                ORDER BY name
                """)
                .param(userId)
                .query(OwnedVenue.class)
                .list();
    }

    public record OwnedVenue(long id, String name, String slug, String status) {
    }
}
