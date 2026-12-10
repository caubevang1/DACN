package vn.musicbox.owner.controller;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.Valid;
import vn.musicbox.ingestion.dto.SourceDtos.SourceCreated;
import vn.musicbox.ingestion.dto.SourceDtos.SourcePage;
import vn.musicbox.ingestion.service.SourceAdminService;
import vn.musicbox.owner.dto.OwnerDtos.AwaitingRow;
import vn.musicbox.owner.dto.OwnerDtos.ConfirmDetail;
import vn.musicbox.owner.dto.OwnerDtos.ConfirmRequest;
import vn.musicbox.owner.dto.OwnerDtos.ConfirmResult;
import vn.musicbox.owner.dto.OwnerDtos.ListingForm;
import vn.musicbox.owner.dto.OwnerDtos.OwnedVenue;
import vn.musicbox.owner.dto.OwnerDtos.OwnerVenueData;
import vn.musicbox.owner.service.OwnerConfirmService;
import vn.musicbox.owner.service.OwnerVenueService;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.security.CurrentUser;
import vn.musicbox.shared.storage.FileStorage.StoredFile;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueEditView;
import vn.musicbox.venue.dto.VenueDtos.AvatarView;
import vn.musicbox.venue.service.VenueAvatarService;

/** Owner portal. Every per-venue endpoint requires owning that venue. */
@RestController
@RequestMapping("/api/owner/venues")
@Validated
public class OwnerVenueController {

    private static final String OWNS = "@ownerAccess.isOwner(#venueId)";

    private final OwnerVenueService venues;
    private final OwnerConfirmService confirm;
    private final SourceAdminService sources;
    private final VenueAvatarService avatars;

    public OwnerVenueController(OwnerVenueService venues, OwnerConfirmService confirm, SourceAdminService sources,
            VenueAvatarService avatars) {
        this.venues = venues;
        this.confirm = confirm;
        this.sources = sources;
        this.avatars = avatars;
    }

    @GetMapping
    public List<OwnedVenue> myVenues() {
        return venues.myVenues(CurrentUser.id());
    }

    // ---------------------------------------------------------------- data

    @GetMapping("/{venueId}")
    @PreAuthorize(OWNS)
    public OwnerVenueData data(@PathVariable long venueId) {
        return venues.data(venueId);
    }

    /** The listing editor's one save; see {@link OwnerVenueService#save}. */
    @PutMapping("/{venueId}")
    @PreAuthorize(OWNS)
    public OwnerVenueData save(@PathVariable long venueId, @Valid @RequestBody ListingForm form) {
        return venues.save(CurrentUser.id(), venueId, form);
    }

    @GetMapping("/{venueId}/info")
    @PreAuthorize(OWNS)
    public VenueEditView info(@PathVariable long venueId) {
        return venues.info(venueId);
    }

    // ---------------------------------------------------------------- avatar

    @PutMapping(path = "/{venueId}/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(OWNS)
    public AvatarView setAvatar(@PathVariable long venueId, @RequestParam("file") MultipartFile file) throws IOException {
        return avatars.upload(CurrentUser.id(), venueId, file.getBytes());
    }

    @DeleteMapping("/{venueId}/avatar")
    @PreAuthorize(OWNS)
    public AvatarView removeAvatar(@PathVariable long venueId) {
        return avatars.removeUpload(CurrentUser.id(), venueId);
    }

    // ---------------------------------------------------------------- new posts

    @PostMapping(path = "/{venueId}/sources", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(OWNS)
    public ResponseEntity<SourceCreated> submit(@PathVariable long venueId,
            @RequestParam(required = false) String text,
            @RequestParam(value = "file", required = false) List<MultipartFile> files,
            @RequestParam(required = false) String url) throws IOException {
        List<byte[]> images = new ArrayList<>();
        if (files != null) {
            for (MultipartFile f : files) {
                if (f != null && !f.isEmpty()) {
                    images.add(f.getBytes());
                }
            }
        }
        SourceCreated created = sources.ownerSubmit(CurrentUser.id(), venueId, text, images, url);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{venueId}/sources")
    @PreAuthorize(OWNS)
    public SourcePage submitted(@PathVariable long venueId) {
        return sources.listOwner(venueId, 30);
    }

    /** Image {@code n} (0-based) of a submitted post; without {@code n}, the first. */
    @GetMapping({"/{venueId}/sources/{id}/file", "/{venueId}/sources/{id}/file/{n}"})
    @PreAuthorize(OWNS)
    public ResponseEntity<byte[]> sourceFile(@PathVariable long venueId, @PathVariable long id,
            @PathVariable(required = false) Integer n) {
        if (!sources.venueOf(id).map(v -> v == venueId).orElse(false)) {
            throw ApiException.notFound("SOURCE_FILE_NOT_FOUND", "Nguồn này không có ảnh");
        }
        StoredFile file = sources.file(id, n == null ? 0 : n);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType() == null ? "image/jpeg" : file.contentType()))
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .body(file.bytes());
    }

    // ---------------------------------------------------------------- changes to confirm

    @GetMapping("/{venueId}/proposals")
    @PreAuthorize(OWNS)
    public List<AwaitingRow> awaiting(@PathVariable long venueId) {
        return confirm.awaiting(venueId);
    }

    @GetMapping("/{venueId}/proposals/{id}")
    @PreAuthorize(OWNS)
    public ConfirmDetail proposal(@PathVariable long venueId, @PathVariable long id) {
        return confirm.detail(venueId, id);
    }

    @PostMapping("/{venueId}/proposals/{id}/confirm")
    @PreAuthorize(OWNS)
    public ConfirmResult confirm(@PathVariable long venueId, @PathVariable long id,
            @Valid @RequestBody ConfirmRequest req) {
        return confirm.confirm(CurrentUser.id(), venueId, id, req);
    }

    @PostMapping("/{venueId}/proposals/{id}/dismiss")
    @PreAuthorize(OWNS)
    public ConfirmResult dismiss(@PathVariable long venueId, @PathVariable long id) {
        return confirm.dismiss(CurrentUser.id(), venueId, id);
    }
}
