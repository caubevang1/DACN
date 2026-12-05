package vn.musicbox.booking.controller;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import vn.musicbox.booking.dto.BookingDtos.AvailabilityView;
import vn.musicbox.booking.dto.BookingDtos.BookingForm;
import vn.musicbox.booking.dto.BookingDtos.BookingView;
import vn.musicbox.booking.dto.BookingDtos.QuoteView;
import vn.musicbox.booking.service.BookingService;
import vn.musicbox.shared.security.CurrentUser;

/** Public availability and price quote; customer bookings. */
@RestController
@RequestMapping("/api")
@Validated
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

    @GetMapping("/venues/{slug}/quote")
    public QuoteView quote(@PathVariable String slug, @RequestParam long roomId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime start,
            @RequestParam @Min(30) @Max(720) int minutes) {
        return bookings.quote(slug, roomId, start, minutes);
    }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingView create(@Valid @RequestBody BookingForm form) {
        return bookings.create(CurrentUser.id(), form);
    }

    @GetMapping("/me/bookings")
    public List<BookingView> mine() {
        return bookings.mine(CurrentUser.id());
    }

    @PostMapping("/me/bookings/{id}/cancel")
    public BookingView cancel(@PathVariable long id) {
        return bookings.cancelByCustomer(CurrentUser.id(), id);
    }
}
