package vn.musicbox.owner.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import vn.musicbox.owner.service.OwnerAccess;
import vn.musicbox.shared.security.CurrentUser;

/** Cổng chủ quán: danh sách quán mình sở hữu (rỗng nếu chưa nhận quán nào). */
@RestController
@RequestMapping("/api/owner/venues")
public class OwnerVenueController {

    private final OwnerAccess ownerAccess;

    public OwnerVenueController(OwnerAccess ownerAccess) {
        this.ownerAccess = ownerAccess;
    }

    @GetMapping
    public List<OwnerAccess.OwnedVenue> myVenues() {
        return ownerAccess.venuesOf(CurrentUser.id());
    }
}
