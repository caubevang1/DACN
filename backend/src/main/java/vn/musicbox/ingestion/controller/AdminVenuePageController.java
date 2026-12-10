package vn.musicbox.ingestion.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import vn.musicbox.ingestion.service.VenuePageAdminService;
import vn.musicbox.ingestion.service.VenuePageAdminService.CrawlAllQueued;
import vn.musicbox.ingestion.service.VenuePageAdminService.CrawlQueued;
import vn.musicbox.ingestion.service.VenuePageAdminService.VenuePageRow;
import vn.musicbox.shared.bulk.Bulk;
import vn.musicbox.shared.bulk.Bulk.BulkIds;
import vn.musicbox.shared.bulk.Bulk.BulkResult;
import vn.musicbox.shared.security.CurrentUser;

/** Fanpages collected by the worker (admin). The page URL itself is edited on the venue form. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
public class AdminVenuePageController {

    private final VenuePageAdminService pages;

    public AdminVenuePageController(VenuePageAdminService pages) {
        this.pages = pages;
    }

    @GetMapping("/api/admin/venue-pages")
    public List<VenuePageRow> list() {
        return pages.list();
    }

    @PostMapping("/api/admin/venue-pages/crawl-all")
    public ResponseEntity<CrawlAllQueued> crawlAll() {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(pages.crawlAll(CurrentUser.id()));
    }

    /** Fetches the fanpage profile pictures now instead of waiting for the monthly refresh. */
    @PostMapping("/api/admin/venue-pages/avatars")
    public ResponseEntity<CrawlAllQueued> fetchAvatars() {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(pages.fetchAvatars(CurrentUser.id()));
    }

    @PostMapping("/api/admin/venue-pages/bulk-crawl")
    public BulkResult bulkCrawl(@Valid @RequestBody BulkIds req) {
        long actor = CurrentUser.id();
        return Bulk.run(req.ids(), id -> pages.crawlNow(actor, id));
    }

    @PostMapping("/api/admin/venue-pages/bulk-avatars")
    public BulkResult bulkAvatars(@Valid @RequestBody BulkIds req) {
        long actor = CurrentUser.id();
        return Bulk.run(req.ids(), id -> pages.fetchAvatar(actor, id));
    }

    @PostMapping("/api/admin/venue-pages/{id}/crawl")
    public ResponseEntity<CrawlQueued> crawl(@PathVariable long id) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(pages.crawlNow(CurrentUser.id(), id));
    }
}
