package vn.musicbox.venue.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.security.CurrentUser;
import vn.musicbox.venue.dto.VenueDtos.VenuePage;
import vn.musicbox.venue.dto.VenueSearchParams;
import vn.musicbox.venue.repository.SavedVenueRepository;
import vn.musicbox.venue.service.VenueQueryService;

/** The signed-in user's saved venues. Search results stay public; the client marks saved ones from {@code ids}. */
@RestController
@RequestMapping("/api/me/saved")
public class SavedVenueController {

    private final SavedVenueRepository saved;
    private final VenueQueryService venues;

    public SavedVenueController(SavedVenueRepository saved, VenueQueryService venues) {
        this.saved = saved;
        this.venues = venues;
    }

    /** Takes the same filters as GET /api/venues. */
    @GetMapping
    public VenuePage list(@Valid VenueSearchParams params) {
        return venues.saved(CurrentUser.id(), params);
    }

    @GetMapping("/ids")
    public List<Long> ids() {
        return saved.venueIds(CurrentUser.id());
    }

    @PutMapping("/{venueId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@PathVariable long venueId) {
        if (!saved.save(CurrentUser.id(), venueId)) {
            throw ApiException.notFound("VENUE_NOT_FOUND", "Không tìm thấy quán");
        }
    }

    @DeleteMapping("/{venueId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable long venueId) {
        saved.remove(CurrentUser.id(), venueId);
    }
}
