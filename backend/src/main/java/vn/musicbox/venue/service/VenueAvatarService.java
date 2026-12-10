package vn.musicbox.venue.service;

import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobTypes;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.storage.FileCleanup;
import vn.musicbox.shared.storage.FileStorage;
import vn.musicbox.shared.storage.FileStorage.StoredFile;
import vn.musicbox.shared.storage.Images;
import vn.musicbox.venue.dto.VenueDtos.AvatarView;
import vn.musicbox.venue.repository.VenueAvatarRepository;
import vn.musicbox.venue.repository.VenueAvatarRepository.Keys;
import vn.musicbox.venue.repository.VenueWriteRepository.FanpageChange;

/**
 * Venue avatar: an uploaded picture (admin or owner) or else the fanpage profile picture the worker collects.
 * Shown through {@code GET /api/venues/{id}/avatar} (URL from {@link AvatarView#urlOf}). Not part of
 * {@code data_version}: proposals never compare it.
 */
@Service
public class VenueAvatarService {

    private final VenueAvatarRepository avatars;
    private final FileStorage storage;
    private final JobQueue jobs;
    private final AuditService audit;

    public VenueAvatarService(VenueAvatarRepository avatars, FileStorage storage, JobQueue jobs, AuditService audit) {
        this.avatars = avatars;
        this.storage = storage;
        this.jobs = jobs;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public StoredFile file(long venueId) {
        String key = avatars.find(venueId).map(Keys::shown)
                .orElseThrow(VenueAvatarService::notFound);
        if (key == null) {
            throw notFound();
        }
        try {
            return storage.get(key);
        } catch (FileStorage.StoredFileNotFoundException e) {
            throw notFound();
        }
    }

    /** Stores the picture as the venue avatar (it wins over the fanpage picture). */
    @Transactional
    public AvatarView upload(long actorId, long venueId, byte[] image) {
        avatars.find(venueId).orElseThrow(VenueAvatarService::venueNotFound);
        String mime = Images.type(image);
        String key = Images.store(storage, "avatars", image, mime);
        FileCleanup.deleteOnRollback(storage, key);
        String old = avatars.setUploaded(venueId, key);
        FileCleanup.deleteAfterCommit(storage, old);
        audit.record(actorId, "VENUE_AVATAR_SET", "venue", venueId, old == null ? null : Map.of("avatarKey", old),
                Map.of("avatarKey", key));
        return AvatarView.of(venueId, key, null);
    }

    /** Removes the uploaded picture; the fanpage picture (if any) shows again. */
    @Transactional
    public AvatarView removeUpload(long actorId, long venueId) {
        Keys keys = avatars.find(venueId).orElseThrow(VenueAvatarService::venueNotFound);
        AvatarView fanpage = AvatarView.of(venueId, null, keys.fanpage());
        if (keys.uploaded() == null) {
            return fanpage;
        }
        avatars.setUploaded(venueId, null);
        FileCleanup.deleteAfterCommit(storage, keys.uploaded());
        audit.record(actorId, "VENUE_AVATAR_REMOVED", "venue", venueId, Map.of("avatarKey", keys.uploaded()), null);
        return fanpage;
    }

    /**
     * After the fanpage URL changed: the old page's picture goes, and the new page's picture is fetched now
     * unless an uploaded one is shown anyway (the monthly schedule catches up later).
     */
    public void fanpageChanged(long venueId, FanpageChange change) {
        FileCleanup.deleteAfterCommit(storage, change.droppedAvatarKey());
        if (change.urlChanged() && change.pageId() != null
                && avatars.find(venueId).map(k -> k.uploaded() == null).orElse(false)) {
            jobs.enqueue(JobTypes.PAGE_AVATAR, Map.of("venuePageId", change.pageId()), null);
        }
    }

    private static ApiException notFound() {
        return ApiException.notFound("VENUE_AVATAR_NOT_FOUND", "Quán chưa có ảnh đại diện");
    }

    private static ApiException venueNotFound() {
        return ApiException.notFound("VENUE_NOT_FOUND", "Không tìm thấy quán");
    }
}
