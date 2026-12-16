package vn.musicbox.booking.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import vn.musicbox.booking.dto.BookingDtos.BookingView;
import vn.musicbox.booking.dto.BookingDtos.ExtendForm;
import vn.musicbox.booking.dto.BookingDtos.ManualBookingForm;
import vn.musicbox.booking.dto.BookingDtos.ScheduleView;
import vn.musicbox.booking.service.BookingService;
import vn.musicbox.shared.security.CurrentUser;

/** Owner side of bookings: daily schedule with customer contacts, confirm/reject/cancel, walk-ins, extension. */
@RestController
@RequestMapping("/api/owner/venues/{venueId}")
@PreAuthorize("@ownerAccess.isOwner(#venueId)")
public class OwnerBookingController {

    private final BookingService bookings;

    public OwnerBookingController(BookingService bookings) {
        this.bookings = bookings;
    }

    @GetMapping("/schedule")
    public ScheduleView schedule(@PathVariable long venueId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return bookings.schedule(venueId, date);
    }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingView manual(@PathVariable long venueId, @Valid @RequestBody ManualBookingForm form) {
        return bookings.createManual(CurrentUser.id(), venueId, form);
    }

    @PostMapping("/bookings/{id}/confirm")
    public BookingView confirm(@PathVariable long venueId, @PathVariable long id) {
        return bookings.decideRoom(CurrentUser.id(), venueId, id, true);
    }

    @PostMapping("/bookings/{id}/reject")
    public BookingView reject(@PathVariable long venueId, @PathVariable long id) {
        return bookings.decideRoom(CurrentUser.id(), venueId, id, false);
    }

    /** Confirms every room still pending in the booking's request. */
    @PostMapping("/bookings/{id}/confirm-request")
    public List<BookingView> confirmRequest(@PathVariable long venueId, @PathVariable long id) {
        return bookings.confirmRequest(CurrentUser.id(), venueId, id);
    }

    @PostMapping("/bookings/{id}/reject-request")
    public List<BookingView> rejectRequest(@PathVariable long venueId, @PathVariable long id) {
        return bookings.rejectRequest(CurrentUser.id(), venueId, id);
    }

    @PostMapping("/bookings/{id}/cancel")
    public BookingView cancel(@PathVariable long venueId, @PathVariable long id) {
        return bookings.cancelByOwner(CurrentUser.id(), venueId, id);
    }

    @PostMapping("/bookings/{id}/check-in")
    public BookingView checkIn(@PathVariable long venueId, @PathVariable long id) {
        return bookings.checkIn(CurrentUser.id(), venueId, id);
    }

    @PostMapping("/bookings/{id}/extend")
    public BookingView extend(@PathVariable long venueId, @PathVariable long id,
            @Valid @RequestBody ExtendForm form) {
        return bookings.extend(CurrentUser.id(), venueId, id, form);
    }
}
