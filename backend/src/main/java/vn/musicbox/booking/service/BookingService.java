package vn.musicbox.booking.service;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vn.musicbox.booking.dto.BookingDtos.AvailabilityView;
import vn.musicbox.booking.dto.BookingDtos.BookingForm;
import vn.musicbox.booking.dto.BookingDtos.BookingView;
import vn.musicbox.booking.dto.BookingDtos.CellView;
import vn.musicbox.booking.dto.BookingDtos.ExtendForm;
import vn.musicbox.booking.dto.BookingDtos.ManualBookingForm;
import vn.musicbox.booking.dto.BookingDtos.PriceLine;
import vn.musicbox.booking.dto.BookingDtos.QuoteView;
import vn.musicbox.booking.dto.BookingDtos.RoomRowView;
import vn.musicbox.booking.dto.BookingDtos.ScheduleView;
import vn.musicbox.booking.repository.BookingRepository;
import vn.musicbox.booking.repository.BookingRepository.ActiveRules;
import vn.musicbox.booking.repository.BookingRepository.BookingRow;
import vn.musicbox.booking.repository.BookingRepository.NewBooking;
import vn.musicbox.booking.repository.BookingRepository.VenueHead;
import vn.musicbox.booking.service.BookingGrid.Grid;
import vn.musicbox.booking.service.BookingGrid.Hold;
import vn.musicbox.booking.service.BookingGrid.Hours;
import vn.musicbox.booking.service.BookingGrid.Room;
import vn.musicbox.booking.service.BookingGrid.Window;
import vn.musicbox.booking.service.BookingPricer.Quote;
import vn.musicbox.booking.service.BookingPricer.Rule;
import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.shared.exception.ApiException;

/**
 * Booking on the API server.
 * <ul>
 * <li>Double booking is stopped by the {@code bookings_no_overlap} exclusion constraint; its error (23P01) becomes
 * 409 SLOT_TAKEN.</li>
 * <li>A customer holds at most {@link #MAX_PENDING} pending bookings; the user row is locked so parallel requests
 * are counted one after another.</li>
 * <li>Times are local (Hanoi) for opening hours and prices; stored and returned as instants.</li>
 * </ul>
 */
@Service
public class BookingService {

    public static final int MAX_PENDING = 2;
    public static final int MAX_DAYS_AHEAD = 30;
    private static final Duration STEP = BookingPricer.STEP;
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");
    private static final String EXCLUSION_VIOLATION = "23P01";

    private final BookingRepository repo;
    private final BookingLifecycle lifecycle;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final Clock clock;
    private final ZoneId zone;

    public BookingService(BookingRepository repo, BookingLifecycle lifecycle, AuditService audit,
            TransactionTemplate tx, JsonMapper json, Clock clock) {
        this.repo = repo;
        this.lifecycle = lifecycle;
        this.audit = audit;
        this.tx = tx;
        this.json = json;
        this.clock = clock;
        this.zone = clock.getZone();
    }

    // ---------------------------------------------------------------- public

    public AvailabilityView availability(String slug, LocalDate date) {
        VenueHead venue = repo.venueBySlug(slug).filter(v -> "ACTIVE".equals(v.status()))
                .orElseThrow(() -> ApiException.notFound("VENUE_NOT_FOUND", "Không tìm thấy quán"));
        checkDate(date);
        return grid(venue, date, now().toLocalDateTime());
    }

    public QuoteView quote(String slug, long roomId, OffsetDateTime start, int minutes) {
        VenueHead venue = repo.venueBySlug(slug)
                .orElseThrow(() -> ApiException.notFound("VENUE_NOT_FOUND", "Không tìm thấy quán"));
        Room room = repo.room(venue.id(), roomId)
                .orElseThrow(() -> ApiException.notFound("ROOM_NOT_FOUND", "Không tìm thấy phòng"));
        Span span = span(start, minutes);
        ActiveRules rules = repo.activeRules(venue.id()).orElseThrow(BookingService::noPriceList);
        return view(BookingPricer.quote(rules.byRoomType().getOrDefault(room.roomTypeId(), List.of()), span.from(),
                span.to()));
    }

    // ---------------------------------------------------------------- customer

    public BookingView create(long userId, BookingForm form) {
        OffsetDateTime now = now();
        BookingRow row = tx.execute(s -> {
            VenueHead venue = repo.venueOfRoom(form.roomId())
                    .orElseThrow(() -> ApiException.notFound("ROOM_NOT_FOUND", "Không tìm thấy phòng"));
            if (!"ACTIVE".equals(venue.status()) || venue.ownerId() == null) {
                throw ApiException.conflict("BOOKING_UNAVAILABLE", "Quán này chưa nhận đặt phòng trực tuyến");
            }
            Room room = repo.room(venue.id(), form.roomId())
                    .orElseThrow(() -> ApiException.conflict("ROOM_INACTIVE", "Phòng này đang tạm ngưng nhận khách"));
            Span span = span(form.start(), form.minutes());
            if (form.minutes() < venue.minBookingMinutes()) {
                throw ApiException.badRequest("BELOW_MIN_BOOKING",
                        "Quán nhận đặt tối thiểu " + venue.minBookingMinutes() + " phút");
            }
            if (form.start().isBefore(now)) {
                throw ApiException.badRequest("START_IN_PAST", "Giờ bắt đầu đã qua, vui lòng chọn giờ khác");
            }
            if (form.start().isAfter(now.plusDays(MAX_DAYS_AHEAD))) {
                throw ApiException.badRequest("TOO_FAR_AHEAD", "Chỉ nhận đặt trước tối đa " + MAX_DAYS_AHEAD + " ngày");
            }
            checkOpen(venue, span);

            repo.lockUser(userId);
            if (repo.pendingCount(userId, now) >= MAX_PENDING) {
                throw ApiException.conflict("TOO_MANY_PENDING", "Bạn đang có " + MAX_PENDING
                        + " đơn chờ quán xác nhận. Vui lòng chờ quán phản hồi hoặc hủy bớt đơn trước khi đặt thêm.");
            }
            String phone = form.contactPhone() != null ? form.contactPhone() : repo.userPhone(userId);
            if (phone == null) {
                throw ApiException.badRequest("PHONE_REQUIRED", "Vui lòng nhập số điện thoại để quán liên hệ");
            }
            ActiveRules rules = repo.activeRules(venue.id()).orElseThrow(BookingService::noPriceList);
            Quote quote = BookingPricer.quote(rules.byRoomType().getOrDefault(room.roomTypeId(), List.of()),
                    span.from(), span.to());

            lifecycle.expireOverdue(now, room.id());
            long id = insert(new NewBooking(room.id(), userId, "ONLINE", form.start(), span.end(), "PENDING",
                    now.plus(BookingLifecycle.HOLD), quote.total(), detail(quote), rules.priceListId(), phone, now));
            BookingRow created = repo.find(id).orElseThrow();
            lifecycle.created(created);
            return created;
        });
        return view(row, true);
    }

    public List<BookingView> mine(long userId) {
        return repo.ofUser(userId, 100).stream().map(b -> view(b, true)).toList();
    }

    public BookingView cancelByCustomer(long userId, long id) {
        OffsetDateTime now = now();
        BookingRow row = tx.execute(s -> {
            BookingRow b = repo.lock(id).filter(r -> r.userId() != null && r.userId() == userId)
                    .orElseThrow(BookingService::notFound);
            boolean pending = "PENDING".equals(b.status()) && b.expiresAt().isAfter(now);
            boolean upcoming = "CONFIRMED".equals(b.status()) && b.start().isAfter(now);
            if (!pending && !upcoming) {
                throw ApiException.conflict("CANNOT_CANCEL", "Đơn này không thể hủy nữa");
            }
            repo.setStatus(id, "CANCELLED", "CUSTOMER_CANCELLED");
            BookingRow after = repo.find(id).orElseThrow();
            lifecycle.cancelledByCustomer(after);
            return after;
        });
        return view(row, true);
    }

    // ---------------------------------------------------------------- owner

    public ScheduleView schedule(long venueId, LocalDate date) {
        VenueHead venue = repo.venueById(venueId)
                .orElseThrow(() -> ApiException.notFound("VENUE_NOT_FOUND", "Không tìm thấy quán"));
        // the owner may still enter a walk-in for the half hour under way
        LocalDateTime cutoff = floorStep(now()).atZoneSameInstant(zone).toLocalDateTime();
        AvailabilityView grid = grid(venue, date, cutoff);
        Range range = range(repo.hours(venueId), date);
        List<BookingView> bookings = repo.holding(venueId, range.from(), range.to(), now()).stream()
                .map(b -> view(b, true)).toList();
        return new ScheduleView(grid, bookings);
    }

    public BookingView confirm(long ownerId, long venueId, long id) {
        OffsetDateTime now = now();
        return ownerChange(ownerId, venueId, id, "BOOKING_CONFIRMED", b -> {
            requirePending(b, now);
            repo.setStatus(id, "CONFIRMED", null);
            BookingRow after = repo.find(id).orElseThrow();
            lifecycle.confirmed(after);
            return after;
        });
    }

    public BookingView reject(long ownerId, long venueId, long id) {
        OffsetDateTime now = now();
        return ownerChange(ownerId, venueId, id, "BOOKING_REJECTED", b -> {
            requirePending(b, now);
            repo.setStatus(id, "CANCELLED", "OWNER_REJECTED");
            BookingRow after = repo.find(id).orElseThrow();
            lifecycle.rejected(after);
            return after;
        });
    }

    public BookingView cancelByOwner(long ownerId, long venueId, long id) {
        OffsetDateTime now = now();
        return ownerChange(ownerId, venueId, id, "BOOKING_CANCELLED", b -> {
            if (!"CONFIRMED".equals(b.status()) || !b.end().isAfter(now)) {
                throw ApiException.conflict("CANNOT_CANCEL", "Chỉ hủy được đơn đã xác nhận và chưa kết thúc");
            }
            repo.setStatus(id, "CANCELLED", "OWNER_CANCELLED");
            BookingRow after = repo.find(id).orElseThrow();
            lifecycle.cancelledByOwner(after);
            return after;
        });
    }

    /** Walk-in or blocked slot, confirmed at once. Walk-ins are priced when the price list covers them. */
    public BookingView createManual(long ownerId, long venueId, ManualBookingForm form) {
        OffsetDateTime now = now();
        BookingRow row = tx.execute(s -> {
            VenueHead venue = repo.venueById(venueId)
                    .orElseThrow(() -> ApiException.notFound("VENUE_NOT_FOUND", "Không tìm thấy quán"));
            Room room = repo.room(venueId, form.roomId())
                    .orElseThrow(() -> ApiException.notFound("ROOM_NOT_FOUND", "Không tìm thấy phòng"));
            Span span = span(form.start(), form.minutes());
            if (form.start().isBefore(floorStep(now))) {
                throw ApiException.badRequest("START_IN_PAST", "Giờ bắt đầu đã qua");
            }
            checkOpen(venue, span);
            Quote quote = "WALK_IN".equals(form.kind()) ? priceIfKnown(venueId, room, span) : null;
            Long listId = quote != null ? repo.activeRules(venueId).map(ActiveRules::priceListId).orElse(null) : null;

            lifecycle.expireOverdue(now, room.id());
            long id = insert(new NewBooking(room.id(), null, form.kind(), form.start(), span.end(), "CONFIRMED", null,
                    quote != null ? quote.total() : null, quote != null ? detail(quote) : null, listId,
                    form.contactPhone(), now));
            BookingRow created = repo.find(id).orElseThrow();
            audit.record(ownerId, "WALK_IN".equals(form.kind()) ? "BOOKING_WALK_IN" : "BOOKING_BLOCK", "booking", id,
                    null, Map.of("room", room.name(), "start", form.start().toString(), "minutes", form.minutes()));
            return created;
        });
        return view(row, true);
    }

    public BookingView extend(long ownerId, long venueId, long id, ExtendForm form) {
        OffsetDateTime now = now();
        return ownerChange(ownerId, venueId, id, "BOOKING_EXTENDED", b -> {
            boolean pending = "PENDING".equals(b.status()) && b.expiresAt().isAfter(now);
            if (!pending && !"CONFIRMED".equals(b.status())) {
                throw ApiException.conflict("CANNOT_EXTEND", "Chỉ gia hạn được đơn đang chờ hoặc đã xác nhận");
            }
            VenueHead venue = repo.venueById(venueId).orElseThrow();
            OffsetDateTime end = b.end().plusMinutes(form.minutes());
            Span span = span(b.start(), (int) Duration.between(b.start(), end).toMinutes());
            checkOpen(venue, span);
            Room room = repo.room(venueId, b.roomId()).orElse(null);
            Quote quote = null;
            if ("ONLINE".equals(b.kind())) {
                ActiveRules rules = repo.activeRules(venueId).orElseThrow(BookingService::noPriceList);
                quote = BookingPricer.quote(room == null ? List.of()
                        : rules.byRoomType().getOrDefault(room.roomTypeId(), List.of()), span.from(), span.to());
            } else if ("WALK_IN".equals(b.kind()) && room != null) {
                quote = priceIfKnown(venueId, room, span);
            }
            lifecycle.expireOverdue(now, b.roomId());
            try {
                repo.extend(id, end, quote != null ? quote.total() : null, quote != null ? detail(quote) : null,
                        quote != null ? repo.activeRules(venueId).map(ActiveRules::priceListId).orElse(null) : null);
            } catch (DataIntegrityViolationException e) {
                throw translate(e);
            }
            BookingRow after = repo.find(id).orElseThrow();
            lifecycle.extended(after);
            return after;
        });
    }

    // ---------------------------------------------------------------- helpers

    private interface Change {
        BookingRow apply(BookingRow booking);
    }

    private BookingView ownerChange(long ownerId, long venueId, long id, String action, Change change) {
        BookingRow row = tx.execute(s -> {
            BookingRow before = repo.lock(id).filter(b -> b.venueId() == venueId)
                    .orElseThrow(BookingService::notFound);
            BookingRow after = change.apply(before);
            audit.record(ownerId, action, "booking", id, snapshot(before), snapshot(after));
            return after;
        });
        return view(row, true);
    }

    private static Map<String, Object> snapshot(BookingRow b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", b.status());
        m.put("cancelReason", b.cancelReason());
        m.put("start", b.start().toString());
        m.put("end", b.end().toString());
        m.put("priceTotal", b.priceTotal());
        return m;
    }

    private void requirePending(BookingRow b, OffsetDateTime now) {
        if (!"PENDING".equals(b.status())) {
            throw ApiException.conflict("NOT_PENDING", "Đơn này không còn chờ xác nhận");
        }
        if (!b.expiresAt().isAfter(now)) {
            throw ApiException.conflict("BOOKING_EXPIRED", "Đơn đã quá hạn xác nhận và tự hủy");
        }
    }

    private long insert(NewBooking booking) {
        try {
            return repo.insert(booking);
        } catch (DataIntegrityViolationException e) {
            throw translate(e);
        }
    }

    /** 23P01 (exclusion violation): someone holds an overlapping slot. */
    private static RuntimeException translate(DataIntegrityViolationException e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && EXCLUSION_VIOLATION.equals(sql.getSQLState())) {
                return ApiException.conflict("SLOT_TAKEN",
                        "Khung giờ này vừa có người đặt. Vui lòng xem lại lịch và chọn giờ khác.");
            }
        }
        return e;
    }

    private Quote priceIfKnown(long venueId, Room room, Span span) {
        List<Rule> rules = repo.activeRules(venueId).map(r -> r.byRoomType().get(room.roomTypeId())).orElse(null);
        if (rules == null) {
            return null;
        }
        try {
            return BookingPricer.quote(rules, span.from(), span.to());
        } catch (ApiException e) {
            return null;
        }
    }

    /** Local [from, to) of a booking; start on the 30-minute grid, length a multiple of 30 minutes. */
    private record Span(LocalDateTime from, LocalDateTime to, OffsetDateTime end) {
    }

    private Span span(OffsetDateTime start, int minutes) {
        if (start.toEpochSecond() % STEP.toSeconds() != 0 || start.getNano() != 0) {
            throw ApiException.badRequest("INVALID_START", "Giờ bắt đầu phải tròn 30 phút (ví dụ 19:00, 19:30)");
        }
        if (minutes <= 0 || minutes % STEP.toMinutes() != 0) {
            throw ApiException.badRequest("INVALID_DURATION", "Thời lượng phải là bội số của 30 phút");
        }
        LocalDateTime from = start.atZoneSameInstant(zone).toLocalDateTime();
        return new Span(from, from.plusMinutes(minutes), start.plusMinutes(minutes));
    }

    private void checkOpen(VenueHead venue, Span span) {
        if (!repo.openDuring(venue.id(), span.from(), span.to())) {
            throw ApiException.badRequest("OUTSIDE_OPENING_HOURS", "Quán không mở cửa trong khung giờ này");
        }
    }

    private void checkDate(LocalDate date) {
        LocalDate today = LocalDate.now(clock);
        if (date.isBefore(today.minusDays(1)) || date.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw ApiException.badRequest("DATE_OUT_OF_RANGE",
                    "Chỉ xem được lịch từ hôm nay đến " + MAX_DAYS_AHEAD + " ngày tới");
        }
    }

    private record Range(OffsetDateTime from, OffsetDateTime to) {
    }

    /** Instants covered by the business day's grid (whole calendar day when closed). */
    private Range range(List<Hours> hours, LocalDate date) {
        List<Window> windows = BookingGrid.windows(hours, date);
        LocalDateTime from = windows.isEmpty() ? date.atStartOfDay() : windows.getFirst().from();
        LocalDateTime to = windows.stream().map(Window::to).max(LocalDateTime::compareTo)
                .orElse(date.plusDays(1).atStartOfDay());
        return new Range(offset(from.truncatedTo(ChronoUnit.HOURS)), offset(to.plusHours(1)));
    }

    private AvailabilityView grid(VenueHead venue, LocalDate date, LocalDateTime cutoff) {
        List<Hours> hours = repo.hours(venue.id());
        List<Room> rooms = repo.rooms(venue.id());
        ActiveRules rules = repo.activeRules(venue.id()).orElse(null);
        Range range = range(hours, date);
        List<Hold> holds = repo.holding(venue.id(), range.from(), range.to(), now()).stream()
                .map(b -> new Hold(b.roomId(), local(b.start()), local(b.end()))).toList();
        Grid grid = BookingGrid.build(date, hours, rooms, holds, rules != null ? rules.byRoomType() : Map.of(),
                cutoff);

        String reason = null;
        if (venue.ownerId() == null) {
            reason = "Quán chưa có chủ quán quản lý trên hệ thống nên chưa nhận đặt phòng trực tuyến.";
        } else if (rules == null) {
            reason = "Quán chưa có bảng giá nên chưa nhận đặt phòng trực tuyến.";
        } else if (rooms.isEmpty()) {
            reason = "Quán chưa khai báo danh sách phòng nên chưa nhận đặt phòng trực tuyến.";
        }
        List<RoomRowView> rows = grid.rows().stream().map(r -> new RoomRowView(r.room().id(), r.room().name(),
                r.room().roomTypeId(), r.room().roomType(), r.room().minCapacity(), r.room().maxCapacity(),
                r.cells().stream().map(c -> new CellView(c.status(), c.halves(), c.pricePerHour())).toList()))
                .toList();
        return new AvailabilityView(venue.id(), venue.slug(), venue.name(), date, !grid.columns().isEmpty(),
                reason == null, reason, venue.minBookingMinutes(), grid.columns().stream().map(this::offset).toList(),
                rows);
    }

    private String detail(Quote quote) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (BookingPricer.Line l : quote.lines()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("from", l.from().format(HHMM));
            m.put("to", l.to().format(HHMM));
            m.put("price_per_hour", l.pricePerHour());
            m.put("amount", l.amount());
            lines.add(m);
        }
        return json.writeValueAsString(lines);
    }

    private static QuoteView view(Quote quote) {
        return new QuoteView(quote.total(), quote.lines().stream().map(l -> new PriceLine(l.from().format(HHMM),
                l.to().format(HHMM), l.pricePerHour(), l.amount())).toList());
    }

    private BookingView view(BookingRow b, boolean withContact) {
        List<PriceLine> lines = new ArrayList<>();
        if (b.priceDetail() != null) {
            for (JsonNode n : json.readTree(b.priceDetail())) {
                lines.add(new PriceLine(n.path("from").asString(), n.path("to").asString(),
                        n.path("price_per_hour").asInt(), n.path("amount").asInt()));
            }
        }
        return new BookingView(b.id(), b.venueId(), b.venueSlug(), b.venueName(), b.roomId(), b.roomName(),
                b.roomType(), b.kind(), toZone(b.start()), toZone(b.end()), b.status(), b.cancelReason(),
                b.expiresAt() != null ? toZone(b.expiresAt()) : null, b.priceTotal(), lines,
                withContact ? b.customerName() : null, withContact ? b.contactPhone() : null, toZone(b.createdAt()));
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }

    private static OffsetDateTime floorStep(OffsetDateTime t) {
        long s = t.toEpochSecond();
        return OffsetDateTime.ofInstant(java.time.Instant.ofEpochSecond(s - Math.floorMod(s, STEP.toSeconds())),
                t.getOffset());
    }

    private LocalDateTime local(OffsetDateTime t) {
        return t.atZoneSameInstant(zone).toLocalDateTime();
    }

    private OffsetDateTime offset(LocalDateTime t) {
        return t.atZone(zone).toOffsetDateTime();
    }

    private OffsetDateTime toZone(OffsetDateTime t) {
        return t.atZoneSameInstant(zone).toOffsetDateTime();
    }

    private static ApiException notFound() {
        return ApiException.notFound("BOOKING_NOT_FOUND", "Không tìm thấy đơn đặt phòng");
    }

    private static ApiException noPriceList() {
        return ApiException.conflict("BOOKING_UNAVAILABLE", "Quán chưa có bảng giá nên chưa nhận đặt phòng");
    }
}
