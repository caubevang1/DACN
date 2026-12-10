package vn.musicbox.booking.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import vn.musicbox.booking.dto.BookingDtos.AvailabilityView;
import vn.musicbox.booking.dto.BookingDtos.BookingForm;
import vn.musicbox.booking.dto.BookingDtos.BookingView;
import vn.musicbox.booking.dto.BookingDtos.CancelForm;
import vn.musicbox.booking.service.BookingService;
import vn.musicbox.shared.security.CurrentUser;

/** Public availability; customer bookings. */
@RestController
@RequestMapping("/api")
public class BookingController {

    private final BookingService bookings;

    public BookingController(BookingService bookings) {
        this.bookings = bookings;
    }

    /** Grid of one business day: rooms x hours, no customer data. */
    @GetMapping("/venues/{slug}/availability")
    public AvailabilityView availability(@PathVariable String slug,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return bookings.availability(slug, date);
    }

    /** One request: a booking per room, returned in grid order. */
    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public List<BookingView> create(@Valid @RequestBody BookingForm form) {
        return bookings.create(CurrentUser.id(), form);
    }

    @GetMapping("/me/bookings")
    public List<BookingView> mine() {
        return bookings.mine(CurrentUser.id());
    }

    /** Body optional: {"reason": "..."} is passed on to the venue. */
    @PostMapping("/me/bookings/{id}/cancel")
    public BookingView cancel(@PathVariable long id, @Valid @RequestBody(required = false) CancelForm form) {
        return bookings.cancelByCustomer(CurrentUser.id(), id, form == null ? null : form.reason());
    }
}
