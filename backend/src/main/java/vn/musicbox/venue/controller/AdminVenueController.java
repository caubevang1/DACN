package vn.musicbox.venue.controller;

import java.io.IOException;
import java.util.List;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import vn.musicbox.shared.bulk.Bulk;
import vn.musicbox.shared.bulk.Bulk.BulkResult;
import vn.musicbox.shared.bulk.Bulk.BulkStatus;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.security.CurrentUser;
import vn.musicbox.venue.dto.AdminVenueDtos.AdminVenuePage;
import vn.musicbox.venue.dto.AdminVenueDtos.ChainOption;
import vn.musicbox.venue.dto.AdminVenueDtos.ImportReport;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueEditView;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueForm;
import vn.musicbox.venue.dto.VenueDtos.AvatarView;
import vn.musicbox.venue.service.VenueAdminService;
import vn.musicbox.venue.service.VenueAvatarService;

/** Venue admin: list in any status, create, edit, CSV import. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
@Validated
public class AdminVenueController {

    private final VenueAdminService admin;
    private final VenueAvatarService avatars;

    public AdminVenueController(VenueAdminService admin, VenueAvatarService avatars) {
        this.admin = admin;
        this.avatars = avatars;
    }

    @GetMapping("/api/admin/venues")
    public AdminVenuePage list(@RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String ward,
            @RequestParam(defaultValue = "false") boolean missingLocation,
            @RequestParam(defaultValue = "false") boolean hasOwner,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return admin.list(q, status, ward, missingLocation, hasOwner, page, size);
    }

    @GetMapping("/api/admin/venues/{id}")
    public VenueEditView get(@PathVariable long id) {
        return admin.get(id);
    }

    @PostMapping("/api/admin/venues")
    public ResponseEntity<VenueEditView> create(@Valid @RequestBody VenueForm form) {
        return ResponseEntity.status(HttpStatus.CREATED).body(admin.create(CurrentUser.id(), form));
    }

    @PutMapping("/api/admin/venues/{id}")
    public VenueEditView update(@PathVariable long id, @Valid @RequestBody VenueForm form) {
        return admin.update(CurrentUser.id(), id, form);
    }

    /** Shows, hides or closes the selected venues. */
    @PostMapping("/api/admin/venues/bulk-status")
    public BulkResult bulkStatus(@Valid @RequestBody BulkStatus req) {
        long actor = CurrentUser.id();
        return Bulk.run(req.ids(), id -> admin.setStatus(actor, id, req.status()));
    }

    @PutMapping(path = "/api/admin/venues/{id}/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AvatarView setAvatar(@PathVariable long id, @RequestParam("file") MultipartFile file) throws IOException {
        return avatars.upload(CurrentUser.id(), id, file.getBytes());
    }

    @DeleteMapping("/api/admin/venues/{id}/avatar")
    public AvatarView removeAvatar(@PathVariable long id) {
        return avatars.removeUpload(CurrentUser.id(), id);
    }

    @GetMapping("/api/admin/chains")
    public List<ChainOption> chains() {
        return admin.chains();
    }

    /** Dry run (default) returns only the report; a real import adds the valid rows and reports the others. */
    @PostMapping(path = "/api/admin/venues/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportReport> importCsv(@RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "true") boolean dryRun) throws IOException {
        if (file.isEmpty()) {
            throw ApiException.badRequest("CSV_EMPTY", "Tệp CSV trống");
        }
        return ResponseEntity.ok(admin.importCsv(CurrentUser.id(), file.getBytes(), dryRun));
    }
}
