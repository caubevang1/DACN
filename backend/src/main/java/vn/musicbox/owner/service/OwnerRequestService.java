package vn.musicbox.owner.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import vn.musicbox.notification.service.Notifier;
import vn.musicbox.owner.dto.OwnerDtos.MyRequest;
import vn.musicbox.owner.dto.OwnerDtos.RequestPage;
import vn.musicbox.owner.repository.OwnerRequestRepository;
import vn.musicbox.owner.repository.OwnerRequestRepository.Kind;
import vn.musicbox.owner.repository.OwnerRequestRepository.Locked;
import vn.musicbox.owner.repository.OwnerRequestRepository.VenueLock;
import vn.musicbox.review.repository.ProposalRepository;
import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.storage.FileStorage.StoredFile;

/**
 * Claims (a user asks to become the venue's owner) and removal requests (take down the venue, its prices
 * or events). Both go to the admin, who reviews the evidence; the requester is notified of the result.
 */
@Service
public class OwnerRequestService {

    public static final Set<String> SCOPES = Set.of("VENUE", "PRICE_LIST", "EVENTS", "OTHER");
    /** OWNER: holds the business licence; MANAGER: runs the venue for the owner; FANPAGE: admin of its page. */
    public static final Set<String> ROLES = Set.of("OWNER", "MANAGER", "FANPAGE", "OTHER");
    private static final Map<String, String> SCOPE_LABEL = Map.of("VENUE", "gỡ quán khỏi hệ thống",
            "PRICE_LIST", "gỡ bảng giá", "EVENTS", "gỡ các sự kiện", "OTHER", "gỡ thông tin");

    private final OwnerRequestRepository repo;
    private final ProposalRepository proposals;
    private final EvidenceFiles files;
    private final Notifier notifier;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    public OwnerRequestService(OwnerRequestRepository repo, ProposalRepository proposals, EvidenceFiles files,
            Notifier notifier, AuditService audit, TransactionTemplate tx, Clock clock) {
        this.repo = repo;
        this.proposals = proposals;
        this.files = files;
        this.notifier = notifier;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ claims

    public long claim(long userId, long venueId, String role, List<byte[]> evidence, String message) {
        String note = message == null || message.isBlank() ? null : message.strip();
        if (note != null && note.length() > 1000) {
            throw ApiException.badRequest("CLAIM_MESSAGE_TOO_LONG", "Lời nhắn tối đa 1000 ký tự");
        }
        if (role != null && !ROLES.contains(role)) {
            throw ApiException.badRequest("CLAIM_ROLE_INVALID", "Chọn vai trò của bạn ở quán");
        }
        if ("OTHER".equals(role) && note == null) {
            throw ApiException.badRequest("CLAIM_MESSAGE_REQUIRED", "Ghi rõ lý do trong lời nhắn");
        }
        if (evidence.isEmpty()) {
            throw ApiException.badRequest("EVIDENCE_REQUIRED", "Cần gửi kèm bằng chứng sở hữu quán");
        }
        checkClaimable(userId, venue(venueId));
        List<String> keys = files.storeAll(evidence);
        return files.orDelete(keys, () -> tx.execute(s -> {
            VenueLock venue = venue(venueId);
            checkClaimable(userId, venue);
            long id;
            try {
                id = repo.insertClaim(venueId, userId, role, keys, note);
            } catch (DuplicateKeyException e) {
                throw ApiException.conflict("CLAIM_PENDING", "Bạn đã gửi yêu cầu nhận quán này, đang chờ duyệt");
            }
            audit.record(userId, "CLAIM_CREATED", "owner_claim", id, null,
                    role == null ? Map.of("venueId", venueId) : Map.of("venueId", venueId, "role", role));
            return id;
        }));
    }

    public void approveClaim(long adminId, long id) {
        tx.executeWithoutResult(s -> {
            Locked claim = pending(Kind.CLAIM, id);
            VenueLock venue = venue(claim.venueId());
            if ("MERGED".equals(venue.status())) {
                throw ApiException.conflict("VENUE_MERGED", "Quán đã được gộp vào quán khác; hãy từ chối yêu cầu");
            }
            if (venue.ownerId() != null && venue.ownerId() != claim.userId()) {
                throw ApiException.conflict("VENUE_HAS_OWNER", "Quán đã có chủ; cần gỡ chủ cũ trước khi duyệt");
            }
            OffsetDateTime now = OffsetDateTime.now(clock);
            repo.setOwner(venue.id(), claim.userId());
            repo.review(Kind.CLAIM, id, "APPROVED", adminId, null, now);
            notifier.notify(claim.userId(), Notifier.OTHER, "Yêu cầu nhận quán " + venue.name()
                    + " đã được duyệt. Từ nay bạn quản lý thông tin, giờ mở cửa, phòng và bảng giá của quán.",
                    null, "/owner/venues/" + venue.id());
            for (Locked other : repo.otherPendingClaims(venue.id(), id)) {
                String note = "Quán đã được xác nhận cho chủ quán khác";
                repo.review(Kind.CLAIM, other.id(), "REJECTED", adminId, note, now);
                notifier.notify(other.userId(), Notifier.OTHER,
                        "Yêu cầu nhận quán " + venue.name() + " không được duyệt: " + note + ".", null, "/owner");
            }
            audit.record(adminId, "CLAIM_APPROVED", "owner_claim", id, null,
                    Map.of("venueId", venue.id(), "ownerId", claim.userId()));
        });
    }

    public void rejectClaim(long adminId, long id, String note) {
        tx.executeWithoutResult(s -> {
            Locked claim = pending(Kind.CLAIM, id);
            VenueLock venue = venue(claim.venueId());
            repo.review(Kind.CLAIM, id, "REJECTED", adminId, note.strip(), OffsetDateTime.now(clock));
            notifier.notify(claim.userId(), Notifier.OTHER,
                    "Yêu cầu nhận quán " + venue.name() + " không được duyệt: " + note.strip(), null, "/owner");
            audit.record(adminId, "CLAIM_REJECTED", "owner_claim", id, null, Map.of("note", note.strip()));
        });
    }

    // ------------------------------------------------------------------ removal requests

    /** The owner may send without evidence; anyone else must prove they speak for the venue. */
    public long requestRemoval(long userId, long venueId, String scope, String reason, List<byte[]> evidence) {
        if (scope == null || !SCOPES.contains(scope)) {
            throw ApiException.badRequest("REMOVAL_SCOPE_INVALID", "Chọn nội dung cần gỡ");
        }
        String text = reason == null ? "" : reason.strip();
        if (text.isEmpty() || text.length() > 2000) {
            throw ApiException.badRequest("REMOVAL_REASON_INVALID", "Cần ghi lý do (tối đa 2000 ký tự)");
        }
        VenueLock venue = venue(venueId);
        if ("MERGED".equals(venue.status())) {
            throw ApiException.conflict("VENUE_MERGED", "Quán đã được gộp vào quán khác");
        }
        boolean owner = venue.ownerId() != null && venue.ownerId() == userId;
        if (!owner && evidence.isEmpty()) {
            throw ApiException.badRequest("EVIDENCE_REQUIRED",
                    "Cần gửi kèm bằng chứng bạn là chủ hoặc đại diện của quán");
        }
        List<String> keys = files.storeAll(evidence);
        return files.orDelete(keys, () -> tx.execute(s -> {
            long id;
            try {
                id = repo.insertRemoval(venueId, userId, scope, text, keys);
            } catch (DuplicateKeyException e) {
                throw ApiException.conflict("REMOVAL_PENDING", "Bạn đã gửi yêu cầu gỡ thông tin của quán này, đang chờ xử lý");
            }
            audit.record(userId, "REMOVAL_REQUESTED", "removal_request", id, null,
                    Map.of("venueId", venueId, "scope", scope));
            return id;
        }));
    }

    /** DONE applies the request (hide venue, retire the price list, delete current events); OTHER is handled by hand. */
    public void resolveRemoval(long adminId, long id, String action, String note) {
        String cleanNote = note == null || note.isBlank() ? null : note.strip();
        if ("REJECTED".equals(action) && cleanNote == null) {
            throw ApiException.badRequest("NOTE_REQUIRED", "Cần ghi lý do từ chối");
        }
        tx.executeWithoutResult(s -> {
            Locked req = pending(Kind.REMOVAL, id);
            VenueLock venue = venue(req.venueId());
            OffsetDateTime now = OffsetDateTime.now(clock);
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("venueId", venue.id());
            after.put("scope", req.scope());
            after.put("action", action);
            String label = SCOPE_LABEL.getOrDefault(req.scope(), "gỡ thông tin");
            if ("DONE".equals(action)) {
                switch (req.scope()) {
                    case "VENUE" -> {
                        if (!"MERGED".equals(venue.status())) {
                            repo.hideVenue(venue.id());
                        }
                    }
                    case "PRICE_LIST" -> {
                        after.put("supersededPriceListId", proposals.supersedeActive(venue.id()).orElse(null));
                        proposals.bumpVenue(venue.id());
                    }
                    case "EVENTS" -> {
                        List<String> titles = repo.deleteCurrentEvents(venue.id(), LocalDate.now(clock));
                        after.put("deletedEvents", titles);
                        proposals.bumpVenue(venue.id());
                    }
                    default -> {
                    }
                }
                notifier.notify(req.userId(), Notifier.OTHER, "Yêu cầu " + label + " của quán " + venue.name()
                        + " đã được xử lý." + (cleanNote == null ? "" : " Ghi chú: " + cleanNote), null, null);
            } else {
                notifier.notify(req.userId(), Notifier.OTHER, "Yêu cầu " + label + " của quán " + venue.name()
                        + " không được chấp nhận: " + cleanNote, null, null);
            }
            repo.review(Kind.REMOVAL, id, action, adminId, cleanNote, now);
            audit.record(adminId, "DONE".equals(action) ? "REMOVAL_DONE" : "REMOVAL_REJECTED", "removal_request", id,
                    null, after);
        });
    }

    // ------------------------------------------------------------------ shared

    public List<MyRequest> mine(Kind kind, long userId) {
        return repo.mine(kind, userId);
    }

    public RequestPage list(Kind kind, String status, int limit) {
        return new RequestPage(repo.list(kind, "ALL".equals(status) ? null : status, limit), repo.pending(kind));
    }

    /** Evidence file {@code index} (0-based) of a request. */
    public StoredFile evidence(Kind kind, long id, int index) {
        String key = repo.evidenceKey(kind, id, index)
                .orElseThrow(() -> ApiException.notFound("EVIDENCE_NOT_FOUND", "Yêu cầu này không có tệp bằng chứng"));
        return files.get(key);
    }

    private Locked pending(Kind kind, long id) {
        Locked r = repo.lock(kind, id)
                .orElseThrow(() -> ApiException.notFound("REQUEST_NOT_FOUND", "Không tìm thấy yêu cầu"));
        if (!"PENDING".equals(r.status())) {
            throw ApiException.conflict("REQUEST_ALREADY_REVIEWED", "Yêu cầu này đã được xử lý");
        }
        return r;
    }

    /** Locks the venue row when called inside a transaction. */
    private VenueLock venue(long venueId) {
        return repo.lockVenue(venueId)
                .orElseThrow(() -> ApiException.notFound("VENUE_NOT_FOUND", "Không tìm thấy quán"));
    }

    private static void checkClaimable(long userId, VenueLock venue) {
        if ("MERGED".equals(venue.status())) {
            throw ApiException.conflict("VENUE_MERGED", "Quán đã được gộp vào quán khác, hãy nhận quán chính");
        }
        if (venue.ownerId() != null) {
            throw venue.ownerId() == userId
                    ? ApiException.conflict("ALREADY_OWNER", "Bạn đã là chủ quán này")
                    : ApiException.conflict("VENUE_HAS_OWNER",
                            "Quán đã có chủ xác nhận; nếu đây là nhầm lẫn, hãy liên hệ quản trị viên");
        }
    }
}
