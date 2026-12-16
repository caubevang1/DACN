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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vn.musicbox.booking.dto.BookingDtos.AvailabilityView;
import vn.musicbox.booking.dto.BookingDtos.BookingForm;
import vn.musicbox.booking.dto.BookingDtos.BookingItem;
import vn.musicbox.booking.dto.BookingDtos.BookingView;
import vn.musicbox.booking.dto.BookingDtos.CellView;
import vn.musicbox.booking.dto.BookingDtos.ExtendForm;
import vn.musicbox.booking.dto.BookingDtos.ManualBookingForm;
import vn.musicbox.booking.dto.BookingDtos.PriceLine;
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
import vn.musicbox.venue.dto.VenueDtos.AvatarView;

/**
 * Booking on the API server.
 * <ul>
 * <li>Double booking is stopped by the {@code bookings_no_overlap} exclusion constraint; its error (23P01, or a
 * 40P01 deadlock between two simultaneous inserts) becomes 409 SLOT_TAKEN.</li>
 * <li>A customer holds at most {@link #MAX_PENDING} pending requests (the rooms booked together count once); the
 * user row is locked so parallel requests are counted one after another.</li>
 * <li>Times are local (Hanoi) for opening hours and prices; stored and returned as instants.</li>
 * </ul>
 */
@Service
public class BookingService {

    public static final int MAX_PENDING = 2;
    public static final int MAX_DAYS_AHEAD = 30;
    private static final Duration STEP = BookingPricer.STEP;
    private static final Duration CHECK_IN_EARLY = Duration.ofMinutes(30);
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");
    private static final String EXCLUSION_VIOLATION = "23P01";
    private static final String DEADLOCK = "40P01";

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
        return grid(venue, date, now().toLocalDateTime(), true);
    }

    // ---------------------------------------------------------------- customer

    /**
     * One request: a booking per room, all made or none. The rooms belong to one venue and one business day, each
     * with its own time; they are inserted in grid order so two requests lock rooms in the same order.
     */
    public List<BookingView> create(long userId, BookingForm form) {
        OffsetDateTime now = now();
        List<BookingRow> rows = tx.execute(s -> {
            List<BookingItem> items = form.items();
            VenueHead venue = repo.venueOfRoom(items.getFirst().roomId())
                    .orElseThrow(() -> ApiException.notFound("ROOM_NOT_FOUND", "Không tìm thấy phòng"));
            if (!"ACTIVE".equals(venue.status()) || venue.ownerId() == null || !venue.acceptsOnline()) {
                throw ApiException.conflict("BOOKING_UNAVAILABLE", "Quán này chưa nhận đặt phòng trực tuyến");
            }
            List<Room> rooms = repo.rooms(venue.id());
            List<Hours> hours = repo.hours(venue.id());
            LocalDate firstDay = items.stream().map(item -> local(item.start()).toLocalDate())
                    .min(Comparator.naturalOrder()).orElseThrow();
            ActiveRules rules = repo.activeRules(venue.id(), firstDay).orElseThrow(BookingService::noPriceList);
            boolean several = items.size() > 1;

            List<Planned> planned = new ArrayList<>();
            LocalDate day = null;
            for (BookingItem item : items) {
                Room room = roomOf(venue, rooms, item.roomId());
                if (planned.stream().anyMatch(p -> p.room().id() == room.id())) {
                    throw ApiException.badRequest("DUPLICATE_ROOM", room.name() + " được chọn hai lần");
                }
                String who = several ? room.name() + ": " : "";
                Span span = span(item.start(), item.minutes());
                if (item.minutes() < venue.minBookingMinutes()) {
                    throw ApiException.badRequest("BELOW_MIN_BOOKING",
                            who + "quán nhận đặt tối thiểu " + venue.minBookingMinutes() + " phút");
                }
                if (item.start().isBefore(now)) {
                    throw ApiException.badRequest("START_IN_PAST", who + "giờ bắt đầu đã qua, vui lòng chọn giờ khác");
                }
                if (item.start().isAfter(now.plusDays(MAX_DAYS_AHEAD))) {
                    throw ApiException.badRequest("TOO_FAR_AHEAD", "Chỉ nhận đặt trước tối đa " + MAX_DAYS_AHEAD + " ngày");
                }
                if (!repo.openDuring(venue.id(), span.from(), span.to())) {
                    throw ApiException.badRequest("OUTSIDE_OPENING_HOURS", who + "quán không mở cửa trong khung giờ này");
                }
                LocalDate itemDay = BookingGrid.businessDate(hours, span.from());
                if (day != null && !day.equals(itemDay)) {
                    throw ApiException.badRequest("ROOMS_DIFFERENT_DAY", "Các phòng trong một lần đặt phải cùng ngày");
                }
                day = itemDay;
                Quote quote = BookingPricer.quote(rules.byRoomType().getOrDefault(room.roomTypeId(), List.of()),
                        span.from(), span.to());
                planned.add(new Planned(room, item.start(), span.end(), quote));
            }
            planned.sort(Comparator.comparingInt(p -> rooms.indexOf(p.room())));

            repo.lockUser(userId);
            if (repo.pendingRequests(userId, now) >= MAX_PENDING) {
                throw ApiException.conflict("TOO_MANY_PENDING", "Bạn đang có " + MAX_PENDING
                        + " lần đặt chờ quán xác nhận. Vui lòng chờ quán phản hồi hoặc hủy bớt đơn trước khi đặt thêm.");
            }
            String phone = form.contactPhone() != null ? form.contactPhone() : repo.userPhone(userId);
            if (phone == null) {
                throw ApiException.badRequest("PHONE_REQUIRED", "Vui lòng nhập số điện thoại để quán liên hệ");
            }

            UUID requestId = UUID.randomUUID();
            List<BookingRow> created = new ArrayList<>();
            for (Planned p : planned) {
                lifecycle.expireOverdue(now, p.room().id());
                long id = insert(new NewBooking(p.room().id(), userId, "ONLINE", p.start(), p.end(), "PENDING",
                        now.plus(BookingLifecycle.HOLD), p.quote().total(), detail(p.quote()), p.quote().lines().getFirst().listId(),
                        phone, null, now, requestId, form.partySize()), several ? p.room().name() : null);
                created.add(repo.find(id).orElseThrow());
            }
            lifecycle.created(created);
            return created;
        });
        return rows.stream().map(b -> view(b, true)).toList();
    }

    private record Planned(Room room, OffsetDateTime start, OffsetDateTime end, Quote quote) {
    }

    /** The venue's active room, or why the room cannot be booked with the others. */
    private Room roomOf(VenueHead venue, List<Room> rooms, long roomId) {
        return rooms.stream().filter(r -> r.id() == roomId).findFirst().orElseThrow(() -> {
            VenueHead other = repo.venueOfRoom(roomId)
                    .orElseThrow(() -> ApiException.notFound("ROOM_NOT_FOUND", "Không tìm thấy phòng"));
            return other.id() != venue.id()
                    ? ApiException.badRequest("ROOMS_DIFFERENT_VENUE", "Các phòng trong một lần đặt phải cùng một quán")
                    : ApiException.conflict("ROOM_INACTIVE", "Phòng này đang tạm ngưng nhận khách");
        });
    }

    public List<BookingView> mine(long userId) {
        return repo.ofUser(userId, 100).stream().map(b -> view(b, true)).toList();
    }

    public BookingView cancelByCustomer(long userId, long id, String reason) {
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
            String note = reason == null || reason.isBlank() ? null : reason.strip();
            if (note != null) {
                repo.setCancelNote(id, note);
            }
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
        AvailabilityView grid = grid(venue, date, cutoff, false);
        Range range = range(repo.hours(venueId), date);
        List<BookingView> bookings = repo.holding(venueId, range.from(), range.to(), now()).stream()
                .map(b -> view(b, true)).toList();
        return new ScheduleView(grid, bookings);
    }

    /** Online and walk-in bookings of all the owner's venues starting on {@code date} (owner home page). */
    public List<BookingView> ofOwner(long ownerId, LocalDate date) {
        OffsetDateTime from = date.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime to = date.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        return repo.ofOwner(ownerId, from, to, now()).stream().map(b -> view(b, true)).toList();
    }

    /** Marks a confirmed booking's customer as arrived, from 30 minutes before the start until the end. */
    public BookingView checkIn(long ownerId, long venueId, long id) {
        OffsetDateTime now = now();
        return ownerChange(ownerId, venueId, id, "BOOKING_CHECKED_IN", b -> {
            if (!"CONFIRMED".equals(b.status()) || "BLOCK".equals(b.kind())) {
                throw ApiException.conflict("CANNOT_CHECK_IN", "Chỉ đánh dấu khách đến cho đơn đã xác nhận");
            }
            if (b.checkedInAt() != null) {
                throw ApiException.conflict("ALREADY_CHECKED_IN", "Đơn này đã đánh dấu khách đến");
            }
            if (now.isBefore(b.start().minus(CHECK_IN_EARLY)) || !now.isBefore(b.end())) {
                throw ApiException.conflict("CHECK_IN_OUT_OF_TIME",
                        "Chỉ đánh dấu khách đến từ 30 phút trước giờ bắt đầu đến khi hết giờ");
            }
            repo.checkIn(id, now);
            return repo.find(id).orElseThrow();
        });
    }

    /** The schedule also allows the owner to decide a single room of a multi-room request. */
    public BookingView decideRoom(long ownerId, long venueId, long id, boolean accept) {
        return ownerChange(ownerId, venueId, id, accept ? "BOOKING_CONFIRMED" : "BOOKING_REJECTED", before -> {
            requirePending(before, now());
            repo.setStatus(id, accept ? "CONFIRMED" : "CANCELLED", accept ? null : "OWNER_REJECTED");
            BookingRow after = repo.find(id).orElseThrow();
            if (accept) lifecycle.confirmed(List.of(after));
            else lifecycle.rejected(List.of(after));
            return after;
        });
    }

    /** Confirms every room still pending in the request of booking {@code id}; the customer gets one notice. */
    public List<BookingView> confirmRequest(long ownerId, long venueId, long id) {
        return requestChange(ownerId, venueId, id, "BOOKING_CONFIRMED", "CONFIRMED", null, lifecycle::confirmed);
    }

    public List<BookingView> rejectRequest(long ownerId, long venueId, long id) {
        return requestChange(ownerId, venueId, id, "BOOKING_REJECTED", "CANCELLED", "OWNER_REJECTED",
                lifecycle::rejected);
    }

    /** {@code notice} tells the customer, in the same transaction as the change. */
    private List<BookingView> requestChange(long ownerId, long venueId, long id, String action, String status,
            String reason, Consumer<List<BookingRow>> notice) {
        OffsetDateTime now = now();
        List<BookingRow> rows = tx.execute(s -> {
            BookingRow clicked = repo.find(id).filter(b -> b.venueId() == venueId)
                    .orElseThrow(BookingService::notFound);
            List<BookingRow> request = clicked.requestId() == null ? repo.lock(id).stream().toList()
                    : repo.lockRequest(venueId, clicked.requestId());
            List<BookingRow> open = request.stream()
                    .filter(b -> "PENDING".equals(b.status()) && b.expiresAt().isAfter(now)).toList();
            if (open.isEmpty()) {
                requirePending(request.stream().filter(b -> b.id() == id).findFirst().orElse(clicked), now);
            }
            List<BookingRow> after = new ArrayList<>();
            for (BookingRow before : open) {
                repo.setStatus(before.id(), status, reason);
                BookingRow changed = repo.find(before.id()).orElseThrow();
                audit.record(ownerId, action, "booking", before.id(), snapshot(before), snapshot(changed));
                after.add(changed);
            }
            notice.accept(after);
            return after;
        });
        return rows.stream().map(b -> view(b, true)).toList();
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
            boolean walkIn = "WALK_IN".equals(form.kind());
            Quote quote = walkIn ? priceIfKnown(venueId, room, span) : null;
            Long listId = quote != null ? quote.lines().getFirst().listId() : null;
            String name = walkIn && form.contactName() != null && !form.contactName().isBlank() ? form.contactName().strip() : null;

            lifecycle.expireOverdue(now, room.id());
            long id = insert(new NewBooking(room.id(), null, form.kind(), form.start(), span.end(), "CONFIRMED", null,
                    quote != null ? quote.total() : null, quote != null ? detail(quote) : null, listId,
                    walkIn ? form.contactPhone() : null, name, now, null, null), null);
            BookingRow created = repo.find(id).orElseThrow();
            audit.record(ownerId, walkIn ? "BOOKING_WALK_IN" : "BOOKING_BLOCK", "booking", id,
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
            Span extra = span(b.end(), form.minutes());
            checkOpen(venue, extra);
            Integer total = b.priceTotal();
            String lines = b.priceDetail();
            // An unpriced walk-in or a block stays unpriced. Never recalculate the original charge.
            if (!"BLOCK".equals(b.kind()) && total != null) {
                Room room = repo.room(venueId, b.roomId()).orElseThrow(BookingService::notFound);
                ActiveRules rules = repo.activeRules(venueId, extra.from().toLocalDate())
                        .orElseThrow(BookingService::noPriceList);
                Quote quote = BookingPricer.quote(rules.byRoomType().getOrDefault(room.roomTypeId(), List.of()),
                        extra.from(), extra.to());
                if (quote.total() > Integer.MAX_VALUE - total) {
                    throw ApiException.badRequest("PRICE_TOO_HIGH", "Tổng tiền vượt mức hỗ trợ");
                }
                total += quote.total();
                var combined = json.createArrayNode();
                if (lines != null) json.readTree(lines).forEach(combined::add);
                json.readTree(detail(quote)).forEach(combined::add);
                lines = json.writeValueAsString(combined);
            }
            lifecycle.expireOverdue(now, b.roomId());
            try {
                repo.extend(id, extra.end(), total, lines);
            } catch (DataIntegrityViolationException | PessimisticLockingFailureException e) {
                throw translate(e, null);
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

    /** {@code roomName}: named in the error when several rooms are booked at once. */
    private long insert(NewBooking booking, String roomName) {
        try {
            return repo.insert(booking);
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException e) {
            throw translate(e, roomName);
        }
    }

    /**
     * 23P01 (exclusion violation): someone holds an overlapping slot. Two overlapping inserts running at the same
     * moment can each wait on the other's index entry, and Postgres then aborts one with 40P01 (deadlock) instead;
     * the user row lock rules out any other cycle here, so that is the same lost race.
     */
    private static RuntimeException translate(DataAccessException e, String roomName) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql
                    && (EXCLUSION_VIOLATION.equals(sql.getSQLState()) || DEADLOCK.equals(sql.getSQLState()))) {
                return ApiException.conflict("SLOT_TAKEN", (roomName != null ? roomName + " vừa có người đặt"
                        : "Khung giờ này vừa có người đặt") + ". Vui lòng xem lại lịch và chọn giờ khác.");
            }
        }
        return e;
    }

    private Quote priceIfKnown(long venueId, Room room, Span span) {
        List<Rule> rules = repo.activeRules(venueId, span.from().toLocalDate()).map(r -> r.byRoomType().get(room.roomTypeId())).orElse(null);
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

    /** {@code online}: the customer's grid, where a slot the price list does not cover cannot be booked. */
    private AvailabilityView grid(VenueHead venue, LocalDate date, LocalDateTime cutoff, boolean online) {
        List<Hours> hours = repo.hours(venue.id());
        List<Room> rooms = repo.rooms(venue.id());
        ActiveRules rules = repo.activeRules(venue.id(), date).orElse(null);
        Range range = range(hours, date);
        List<Hold> holds = repo.holding(venue.id(), range.from(), range.to(), now()).stream()
                .map(b -> new Hold(b.roomId(), local(b.start()), local(b.end()))).toList();
        Grid grid = BookingGrid.build(date, hours, rooms, holds, rules != null ? rules.byRoomType() : Map.of(),
                cutoff, online && rules != null);

        String reason = null;
        if (venue.ownerId() == null) {
            reason = "Quán chưa có chủ quán quản lý trên hệ thống nên chưa nhận đặt phòng trực tuyến.";
        } else if (!venue.acceptsOnline()) {
            reason = "Quán đang tạm ngừng nhận đặt phòng trực tuyến; hãy gọi điện cho quán.";
        } else if (rules == null) {
            reason = "Quán chưa có bảng giá nên chưa nhận đặt phòng trực tuyến.";
        } else if (rooms.isEmpty()) {
            reason = "Quán chưa khai báo danh sách phòng nên chưa nhận đặt phòng trực tuyến.";
        }
        List<RoomRowView> rows = grid.rows().stream().map(r -> new RoomRowView(r.room().id(), r.room().name(),
                r.room().roomTypeId(), r.room().roomType(), r.room().minCapacity(), r.room().maxCapacity(),
                r.cells().stream().map(c -> new CellView(c.status(), c.halves(), c.prices())).toList()))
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
            m.put("price_list_id", l.listId());
            lines.add(m);
        }
        return json.writeValueAsString(lines);
    }

    private BookingView view(BookingRow b, boolean withContact) {
        List<PriceLine> lines = new ArrayList<>();
        if (b.priceDetail() != null) {
            for (JsonNode n : json.readTree(b.priceDetail())) {
                lines.add(new PriceLine(n.path("from").asString(), n.path("to").asString(),
                        n.path("price_per_hour").asInt(), n.path("amount").asInt()));
            }
        }
        return new BookingView(b.id(), b.venueId(), b.venueSlug(), b.venueName(), b.venuePhone(), b.venueAddress(),
                b.roomId(), b.roomName(),
                b.roomType(), b.kind(), toZone(b.start()), toZone(b.end()), b.status(), b.cancelReason(),
                b.expiresAt() != null ? toZone(b.expiresAt()) : null, b.priceTotal(), lines,
                withContact ? b.customerName() : null, withContact ? b.contactPhone() : null, toZone(b.createdAt()),
                b.requestId() != null ? b.requestId().toString() : null, b.partySize(),
                withContact ? b.cancelNote() : null, AvatarView.urlOf(b.venueId(), b.avatarKey()),
                b.checkedInAt() != null ? toZone(b.checkedInAt()) : null);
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
