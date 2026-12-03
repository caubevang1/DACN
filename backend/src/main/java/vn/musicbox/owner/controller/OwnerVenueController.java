package vn.musicbox.owner.controller;

import java.io.IOException;
import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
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
import vn.musicbox.owner.dto.OwnerDtos.OpeningHoursForm;
import vn.musicbox.owner.dto.OwnerDtos.OwnerVenueData;
import vn.musicbox.owner.dto.OwnerDtos.PriceListForm;
import vn.musicbox.owner.dto.OwnerDtos.RoomsForm;
import vn.musicbox.owner.service.OwnerAccess;
import vn.musicbox.owner.service.OwnerConfirmService;
import vn.musicbox.owner.service.OwnerVenueService;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.security.CurrentUser;
import vn.musicbox.shared.storage.FileStorage.StoredFile;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueEditView;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueForm;

/** Owner portal. Every per-venue endpoint requires owning that venue. */
@RestController
@RequestMapping("/api/owner/venues")
@Validated
public class OwnerVenueController {

    private static final String OWNS = "@ownerAccess.isOwner(#venueId)";

    private final OwnerAccess ownerAccess;
    private final OwnerVenueService venues;
    private final OwnerConfirmService confirm;
    private final SourceAdminService sources;

    public OwnerVenueController(OwnerAccess ownerAccess, OwnerVenueService venues, OwnerConfirmService confirm,
            SourceAdminService sources) {
        this.ownerAccess = ownerAccess;
        this.venues = venues;
        this.confirm = confirm;
        this.sources = sources;
    }

    @GetMapping
    public List<OwnerAccess.OwnedVenue> myVenues() {
        return ownerAccess.venuesOf(CurrentUser.id());
    }

    // ---------------------------------------------------------------- data

    @GetMapping("/{venueId}")
    @PreAuthorize(OWNS)
    public OwnerVenueData data(@PathVariable long venueId) {
        return venues.data(venueId);
    }

    @GetMapping("/{venueId}/info")
    @PreAuthorize(OWNS)
    public VenueEditView info(@PathVariable long venueId) {
        return venues.info(venueId);
    }

    @PutMapping("/{venueId}/info")
    @PreAuthorize(OWNS)
    public VenueEditView updateInfo(@PathVariable long venueId, @Valid @RequestBody VenueForm form) {
        return venues.updateInfo(CurrentUser.id(), venueId, form);
    }

    @PutMapping("/{venueId}/opening-hours")
    @PreAuthorize(OWNS)
    public OwnerVenueData updateHours(@PathVariable long venueId, @Valid @RequestBody OpeningHoursForm form) {
        return venues.updateHours(CurrentUser.id(), venueId, form);
    }

    @PutMapping("/{venueId}/rooms")
    @PreAuthorize(OWNS)
    public OwnerVenueData updateRooms(@PathVariable long venueId, @Valid @RequestBody RoomsForm form) {
        return venues.updateRooms(CurrentUser.id(), venueId, form);
    }

    @PutMapping("/{venueId}/price-list")
    @PreAuthorize(OWNS)
    public OwnerVenueData updatePriceList(@PathVariable long venueId, @Valid @RequestBody PriceListForm form) {
        return venues.updatePriceList(CurrentUser.id(), venueId, form);
    }

    // ---------------------------------------------------------------- new posts

    @PostMapping(path = "/{venueId}/sources", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(OWNS)
    public ResponseEntity<SourceCreated> submit(@PathVariable long venueId,
            @RequestParam(required = false) String text,
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(required = false) String url) throws IOException {
        byte[] image = file == null || file.isEmpty() ? null : file.getBytes();
        SourceCreated created = sources.ownerSubmit(CurrentUser.id(), venueId, text, image, url);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{venueId}/sources")
    @PreAuthorize(OWNS)
    public SourcePage submitted(@PathVariable long venueId) {
        return sources.listOwner(venueId, 30);
    }

    @GetMapping("/{venueId}/sources/{id}/file")
    @PreAuthorize(OWNS)
    public ResponseEntity<byte[]> sourceFile(@PathVariable long venueId, @PathVariable long id) {
        if (!sources.venueOf(id).map(v -> v == venueId).orElse(false)) {
            throw ApiException.notFound("SOURCE_FILE_NOT_FOUND", "Nguồn này không có ảnh");
        }
        StoredFile file = sources.file(id);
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
