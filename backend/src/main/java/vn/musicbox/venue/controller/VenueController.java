package vn.musicbox.venue.controller;

import java.time.Duration;
import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import vn.musicbox.shared.storage.FileStorage.StoredFile;
import vn.musicbox.venue.dto.VenueDtos.ChainDetail;
import vn.musicbox.venue.dto.VenueDtos.VenuePage;
import vn.musicbox.venue.dto.VenueDtos.WardCount;
import vn.musicbox.venue.dto.VenueSearchParams;
import vn.musicbox.venue.service.VenueAvatarService;
import vn.musicbox.venue.service.VenueQueryService;

/** Public API: venue search, venue detail and avatar, chains. */
@RestController
public class VenueController {

    private final VenueQueryService venues;
    private final VenueAvatarService avatars;

    public VenueController(VenueQueryService venues, VenueAvatarService avatars) {
        this.venues = venues;
        this.avatars = avatars;
    }

    @GetMapping("/api/venues")
    public VenuePage search(@Valid @ModelAttribute VenueSearchParams params) {
        return venues.search(params);
    }

    @GetMapping("/api/venues/wards")
    public List<WardCount> wards() {
        return venues.wards();
    }

    /** VenueDetail, or {"status": "MERGED", "redirectTo": slug} for merged venues. */
    @GetMapping("/api/venues/{slug}")
    public Object detail(@PathVariable String slug) {
        return venues.bySlug(slug);
    }

    /** Venue avatar image; the URL changes with the picture (?v=...), so it is cached for a year. */
    @GetMapping("/api/venues/{id:\\d+}/avatar")
    public ResponseEntity<byte[]> avatar(@PathVariable long id) {
        StoredFile file = avatars.file(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType() == null ? "image/jpeg" : file.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .header("X-Content-Type-Options", "nosniff")
                .body(file.bytes());
    }

    @GetMapping("/api/chains/{slug}")
    public ChainDetail chain(@PathVariable String slug) {
        return venues.chain(slug);
    }
}
