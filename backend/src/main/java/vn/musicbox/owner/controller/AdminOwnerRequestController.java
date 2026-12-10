package vn.musicbox.owner.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import vn.musicbox.owner.dto.OwnerDtos.RejectRequest;
import vn.musicbox.owner.dto.OwnerDtos.RequestPage;
import vn.musicbox.owner.dto.OwnerDtos.ResolveRequest;
import vn.musicbox.owner.repository.OwnerRequestRepository.Kind;
import vn.musicbox.owner.service.OwnerRequestService;
import vn.musicbox.shared.bulk.Bulk;
import vn.musicbox.shared.bulk.Bulk.BulkIds;
import vn.musicbox.shared.bulk.Bulk.BulkReject;
import vn.musicbox.shared.bulk.Bulk.BulkResolve;
import vn.musicbox.shared.bulk.Bulk.BulkResult;
import vn.musicbox.shared.security.CurrentUser;
import vn.musicbox.shared.storage.FileStorage.StoredFile;

/** Admin queues for venue claims and removal requests. */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@Validated
public class AdminOwnerRequestController {

    private final OwnerRequestService requests;

    public AdminOwnerRequestController(OwnerRequestService requests) {
        this.requests = requests;
    }

    @GetMapping("/claims")
    public RequestPage claims(@RequestParam(defaultValue = "PENDING")
            @Pattern(regexp = "PENDING|APPROVED|REJECTED|ALL") String status) {
        return requests.list(Kind.CLAIM, status, 100);
    }

    /** Evidence file {@code n} (0-based); without {@code n}, the first file. */
    @GetMapping({"/claims/{id}/evidence", "/claims/{id}/evidence/{n}"})
    public ResponseEntity<byte[]> claimEvidence(@PathVariable long id, @PathVariable(required = false) Integer n) {
        return file(requests.evidence(Kind.CLAIM, id, n == null ? 0 : n));
    }

    @PostMapping("/claims/{id}/approve")
    public ResponseEntity<Void> approve(@PathVariable long id) {
        requests.approveClaim(CurrentUser.id(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/claims/{id}/reject")
    public ResponseEntity<Void> reject(@PathVariable long id, @Valid @RequestBody RejectRequest req) {
        requests.rejectClaim(CurrentUser.id(), id, req.note());
        return ResponseEntity.noContent().build();
    }

    /** Claims are approved in the order given; a later claim on an already given venue is skipped. */
    @PostMapping("/claims/bulk-approve")
    public BulkResult bulkApprove(@Valid @RequestBody BulkIds req) {
        long actor = CurrentUser.id();
        return Bulk.run(req.ids(), id -> requests.approveClaim(actor, id));
    }

    @PostMapping("/claims/bulk-reject")
    public BulkResult bulkReject(@Valid @RequestBody BulkReject req) {
        long actor = CurrentUser.id();
        return Bulk.run(req.ids(), id -> requests.rejectClaim(actor, id, req.note()));
    }

    @GetMapping("/removals")
    public RequestPage removals(@RequestParam(defaultValue = "PENDING")
            @Pattern(regexp = "PENDING|DONE|REJECTED|ALL") String status) {
        return requests.list(Kind.REMOVAL, status, 100);
    }

    /** Evidence file {@code n} (0-based); without {@code n}, the first file. */
    @GetMapping({"/removals/{id}/evidence", "/removals/{id}/evidence/{n}"})
    public ResponseEntity<byte[]> removalEvidence(@PathVariable long id, @PathVariable(required = false) Integer n) {
        return file(requests.evidence(Kind.REMOVAL, id, n == null ? 0 : n));
    }

    @PostMapping("/removals/{id}/resolve")
    public ResponseEntity<Void> resolve(@PathVariable long id, @Valid @RequestBody ResolveRequest req) {
        requests.resolveRemoval(CurrentUser.id(), id, req.action(), req.note());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/removals/bulk-resolve")
    public BulkResult bulkResolve(@Valid @RequestBody BulkResolve req) {
        long actor = CurrentUser.id();
        return Bulk.run(req.ids(), id -> requests.resolveRemoval(actor, id, req.action(), req.note()));
    }

    private static ResponseEntity<byte[]> file(StoredFile file) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        file.contentType() == null ? "application/octet-stream" : file.contentType()))
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox")
                .body(file.bytes());
    }
}
