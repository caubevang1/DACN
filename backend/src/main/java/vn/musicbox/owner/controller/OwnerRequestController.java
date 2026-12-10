package vn.musicbox.owner.controller;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import vn.musicbox.owner.dto.OwnerDtos.Created;
import vn.musicbox.owner.dto.OwnerDtos.MyRequest;
import vn.musicbox.owner.repository.OwnerRequestRepository.Kind;
import vn.musicbox.owner.service.OwnerRequestService;
import vn.musicbox.shared.security.CurrentUser;

/** Signed-in users: claim a venue, ask to take information down, follow their requests. */
@RestController
public class OwnerRequestController {

    private final OwnerRequestService requests;

    public OwnerRequestController(OwnerRequestService requests) {
        this.requests = requests;
    }

    @PostMapping(path = "/api/venues/{venueId}/claims", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Created> claim(@PathVariable long venueId,
            @RequestParam(value = "file", required = false) List<MultipartFile> files,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String message) throws IOException {
        long id = requests.claim(CurrentUser.id(), venueId, role, bytes(files), message);
        return ResponseEntity.status(HttpStatus.CREATED).body(new Created(id));
    }

    @PostMapping(path = "/api/venues/{venueId}/removal-requests", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Created> removal(@PathVariable long venueId, @RequestParam String scope,
            @RequestParam String reason,
            @RequestParam(value = "file", required = false) List<MultipartFile> files) throws IOException {
        long id = requests.requestRemoval(CurrentUser.id(), venueId, scope, reason, bytes(files));
        return ResponseEntity.status(HttpStatus.CREATED).body(new Created(id));
    }

    @GetMapping("/api/me/claims")
    public List<MyRequest> myClaims() {
        return requests.mine(Kind.CLAIM, CurrentUser.id());
    }

    @GetMapping("/api/me/removal-requests")
    public List<MyRequest> myRemovals() {
        return requests.mine(Kind.REMOVAL, CurrentUser.id());
    }

    /** Non-empty uploads, in order; several parts may share the name "file". */
    private static List<byte[]> bytes(List<MultipartFile> files) throws IOException {
        List<byte[]> out = new ArrayList<>();
        if (files != null) {
            for (MultipartFile f : files) {
                if (f != null && !f.isEmpty()) {
                    out.add(f.getBytes());
                }
            }
        }
        return out;
    }
}
