package vn.musicbox.ingestion.controller;

import java.io.IOException;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import vn.musicbox.ingestion.dto.SourceDtos.SourceCreated;
import vn.musicbox.ingestion.dto.SourceDtos.SourcePage;
import vn.musicbox.ingestion.service.SourceAdminService;
import vn.musicbox.shared.security.CurrentUser;
import vn.musicbox.shared.storage.FileStorage.StoredFile;

/** Admin source intake: upload price images, paste posts, see processing status. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
@Validated
public class AdminSourceController {

    private final SourceAdminService sources;

    public AdminSourceController(SourceAdminService sources) {
        this.sources = sources;
    }

    @PostMapping(path = "/api/admin/sources/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<SourceCreated> uploadImage(@RequestParam long venueId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String url,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate postedOn)
            throws IOException {
        SourceCreated created = sources.uploadImage(CurrentUser.id(), venueId, file.getBytes(), url, postedOn);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping(path = "/api/admin/sources/post", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<SourceCreated> createPost(@RequestParam long venueId,
            @RequestParam(required = false) String text,
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(required = false) String url,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate postedOn)
            throws IOException {
        byte[] image = file == null || file.isEmpty() ? null : file.getBytes();
        SourceCreated created = sources.createPost(CurrentUser.id(), venueId, text, image, url, postedOn);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/api/admin/sources")
    public SourcePage list(@RequestParam(required = false) Long venueId,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        return sources.list(venueId, limit);
    }

    /** Image {@code n} (0-based) of a source; without {@code n}, the first. */
    @GetMapping({"/api/admin/sources/{id}/file", "/api/admin/sources/{id}/file/{n}"})
    public ResponseEntity<byte[]> file(@PathVariable long id, @PathVariable(required = false) Integer n) {
        StoredFile file = sources.file(id, n == null ? 0 : n);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType() == null ? "image/jpeg" : file.contentType()))
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .body(file.bytes());
    }
}
