package vn.musicbox.venue.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import vn.musicbox.venue.dto.VenueDtos.ChainDetail;
import vn.musicbox.venue.dto.VenueDtos.VenuePage;
import vn.musicbox.venue.dto.VenueDtos.WardCount;
import vn.musicbox.venue.dto.VenueSearchParams;
import vn.musicbox.venue.service.VenueQueryService;

/** Public API: venue search, venue detail, chains. */
@RestController
public class VenueController {

    private final VenueQueryService venues;

    public VenueController(VenueQueryService venues) {
        this.venues = venues;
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

    @GetMapping("/api/chains/{slug}")
    public ChainDetail chain(@PathVariable String slug) {
        return venues.chain(slug);
    }
}
