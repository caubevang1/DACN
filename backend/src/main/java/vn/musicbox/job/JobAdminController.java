package vn.musicbox.job;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import vn.musicbox.job.JobAdminService.JobPage;
import vn.musicbox.shared.bulk.Bulk;
import vn.musicbox.shared.bulk.Bulk.BulkIds;
import vn.musicbox.shared.bulk.Bulk.BulkResult;
import vn.musicbox.shared.security.CurrentUser;

/** Admin endpoints for background jobs. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
@Validated
public class JobAdminController {

    private final JobAdminService jobs;

    public JobAdminController(JobAdminService jobs) {
        this.jobs = jobs;
    }

    @GetMapping("/api/admin/jobs")
    public JobPage list(@RequestParam(required = false) @Pattern(regexp = "PENDING|RUNNING|DONE|FAILED|OPEN") String status,
            @RequestParam(defaultValue = "100") @Min(1) @Max(500) int limit) {
        return jobs.list(status, limit);
    }

    @PostMapping("/api/admin/jobs/retry-failed")
    public JobAdminService.RetriedJobs retryFailed() {
        return jobs.retryAllFailed(CurrentUser.id());
    }

    @PostMapping("/api/admin/jobs/bulk-retry")
    public BulkResult bulkRetry(@Valid @RequestBody BulkIds req) {
        long actor = CurrentUser.id();
        return Bulk.run(req.ids(), id -> jobs.retry(actor, id));
    }

    @PostMapping("/api/admin/jobs/{id}/retry")
    public ResponseEntity<Void> retry(@PathVariable long id) {
        jobs.retry(CurrentUser.id(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/admin/venues/{id}/geocode")
    public ResponseEntity<Map<String, Long>> geocode(@PathVariable long id) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("jobId", jobs.geocodeVenue(CurrentUser.id(), id)));
    }

    /** Normalizes the address and geocodes the selected venues. */
    @PostMapping("/api/admin/venues/bulk-geocode")
    public BulkResult bulkGeocode(@Valid @RequestBody BulkIds req) {
        long actor = CurrentUser.id();
        return Bulk.run(req.ids(), id -> jobs.geocodeVenue(actor, id));
    }

    @PostMapping("/api/admin/venues/geocode-missing")
    public ResponseEntity<JobAdminService.GeocodeQueued> geocodeMissing() {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(jobs.geocodeMissing(CurrentUser.id()));
    }

    @PostMapping("/api/admin/venues/scan-duplicates")
    public ResponseEntity<Map<String, Long>> scanDuplicates() {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("jobId", jobs.scanDuplicates(CurrentUser.id())));
    }
}
