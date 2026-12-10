package vn.musicbox.booking.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import vn.musicbox.booking.dto.BookingDtos.BookingView;
import vn.musicbox.booking.service.BookingService;
import vn.musicbox.shared.security.CurrentUser;

/** Bookings across every venue the signed-in user owns (owner home page); empty for anyone else. */
@RestController
public class OwnerDayController {

    private final BookingService bookings;

    public OwnerDayController(BookingService bookings) {
        this.bookings = bookings;
    }

    @GetMapping("/api/owner/bookings")
    public List<BookingView> day(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return bookings.ofOwner(CurrentUser.id(), date);
    }
}
