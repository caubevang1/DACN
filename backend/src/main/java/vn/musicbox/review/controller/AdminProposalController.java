package vn.musicbox.review.controller;

import java.util.LinkedHashMap;
import java.util.Map;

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
import vn.musicbox.review.dto.ProposalDtos.ApproveAllPreview;
import vn.musicbox.review.dto.ProposalDtos.ApproveRequest;
import vn.musicbox.review.dto.ProposalDtos.ApproveBatch;
import vn.musicbox.review.dto.ProposalDtos.ProposalDetail;
import vn.musicbox.review.dto.ProposalDtos.ProposalPage;
import vn.musicbox.review.dto.ProposalDtos.RejectRequest;
import vn.musicbox.review.dto.ProposalDtos.ReviewResult;
import vn.musicbox.review.service.ProposalService;
import vn.musicbox.shared.bulk.Bulk;
import vn.musicbox.shared.bulk.Bulk.BulkIds;
import vn.musicbox.shared.bulk.Bulk.BulkReject;
import vn.musicbox.shared.bulk.Bulk.BulkResult;
import vn.musicbox.shared.security.CurrentUser;

/** Admin review of AI proposals: approve, edit then approve, or reject; one by one or in bulk. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
@Validated
public class AdminProposalController {

    /** Proposals approved by one "approve all" call; the admin clicks again for the rest. */
    static final int APPROVE_ALL_LIMIT = 500;

    private final ProposalService proposals;

    public AdminProposalController(ProposalService proposals) {
        this.proposals = proposals;
    }

    /** Defaults to pending, highest confidence first ({@code sort=newest}: latest first); {@code status=ALL} includes reviewed ones. */
    @GetMapping("/api/admin/proposals")
    public ProposalPage list(
            @RequestParam(defaultValue = "PENDING") @Pattern(regexp = "PENDING|AWAITING_OWNER|APPROVED|REJECTED|ALL") String status,
            @RequestParam(required = false) @Pattern(regexp = "PRICE_LIST|EVENT|OPENING_HOURS|ADDRESS|MERGE") String type,
            @RequestParam(defaultValue = "confidence") @Pattern(regexp = "confidence|newest") String sort,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return proposals.list("ALL".equals(status) ? null : status, type, sort, page, size);
    }

    @GetMapping("/api/admin/proposals/{id}")
    public ProposalDetail detail(@PathVariable long id) {
        return proposals.detail(id);
    }

    @PostMapping("/api/admin/proposals/{id}/approve")
    public ReviewResult approve(@PathVariable long id, @Valid @RequestBody ApproveRequest req) {
        return proposals.approve(CurrentUser.id(), id, req);
    }

    @PostMapping("/api/admin/proposals/{id}/reject")
    public ReviewResult reject(@PathVariable long id, @Valid @RequestBody RejectRequest req) {
        return proposals.reject(CurrentUser.id(), id, req.note());
    }

    /** Approves the selected proposals that need no human look; the rest stay pending with the reason. */
    @PostMapping("/api/admin/proposals/bulk-approve")
    public BulkResult bulkApprove(@Valid @RequestBody BulkIds req) {
        long actor = CurrentUser.id();
        return Bulk.run(req.ids(), proposals::label, id -> proposals.approveIfClean(actor, id));
    }

    /** Confirm exactly the candidates shown in the preview. No fresh queue selection on POST. */
    @PostMapping("/api/admin/proposals/approve-all")
    public BulkResult approveAll(@Valid @RequestBody ApproveBatch batch,
            @RequestParam(required = false) @Pattern(regexp = "PRICE_LIST|EVENT|OPENING_HOURS|ADDRESS|MERGE") String type) {
        long actor = CurrentUser.id();
        Map<Long, String> items = new LinkedHashMap<>();
        batch.items().forEach(item -> items.putIfAbsent(item.id(), item.fingerprint()));
        return Bulk.run(items.keySet(), proposals::label,
                id -> proposals.approvePreviewed(actor, id, type, items.get(id)));
    }

    /** What {@link #approveAll} would do, for the confirmation dialog; changes nothing. */
    @GetMapping("/api/admin/proposals/approve-all/preview")
    public ApproveAllPreview previewApproveAll(
            @RequestParam(required = false) @Pattern(regexp = "PRICE_LIST|EVENT|OPENING_HOURS|ADDRESS|MERGE") String type) {
        return proposals.previewApproval(type, APPROVE_ALL_LIMIT);
    }

    @PostMapping("/api/admin/proposals/bulk-reject")
    public BulkResult bulkReject(@Valid @RequestBody BulkReject req) {
        long actor = CurrentUser.id();
        return Bulk.run(req.ids(), proposals::label, id -> proposals.reject(actor, id, req.note()));
    }
}
