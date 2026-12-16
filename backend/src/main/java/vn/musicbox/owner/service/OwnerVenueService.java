package vn.musicbox.owner.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import vn.musicbox.owner.dto.OwnerDtos.ListingForm;
import vn.musicbox.owner.dto.OwnerDtos.OpeningHourForm;
import vn.musicbox.owner.dto.OwnerDtos.OwnedVenue;
import vn.musicbox.owner.dto.OwnerDtos.OwnerVenueData;
import vn.musicbox.owner.dto.OwnerDtos.RoomForm;
import vn.musicbox.owner.dto.OwnerDtos.RoomTypeForm;
import vn.musicbox.owner.dto.OwnerDtos.RoomTypeView;
import vn.musicbox.owner.dto.OwnerDtos.RoomView;
import vn.musicbox.owner.dto.OwnerDtos.RoomsPart;
import vn.musicbox.owner.repository.OwnerVenueRepository;
import vn.musicbox.owner.repository.OwnerVenueRepository.VenueHead;
import vn.musicbox.pricing.repository.PriceReadRepository;
import vn.musicbox.pricing.repository.PriceReadRepository.ActivePrice;
import vn.musicbox.pricing.service.PriceRuleChecker;
import vn.musicbox.review.service.OfficialWriter;
import vn.musicbox.review.service.OfficialWriter.PublishedPrice;
import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueEditView;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueForm;
import vn.musicbox.venue.dto.HourRange;
import vn.musicbox.venue.repository.OpeningHoursRepository;
import vn.musicbox.venue.service.OpeningHoursRules;
import vn.musicbox.venue.service.VenueAdminService;

/**
 * Owner portal: the owner's changes are published immediately (no review), version-checked and audited.
 * Status, chain and fanpage stay admin-only.
 */
@Service
public class OwnerVenueService {

    private final OwnerVenueRepository repo;
    private final OpeningHoursRepository hours;
    private final VenueAdminService venues;
    private final PriceReadRepository prices;
    private final OfficialWriter writer;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    public OwnerVenueService(OwnerVenueRepository repo, OpeningHoursRepository hours, VenueAdminService venues,
            PriceReadRepository prices, OfficialWriter writer, AuditService audit, TransactionTemplate tx, Clock clock) {
        this.repo = repo;
        this.hours = hours;
        this.venues = venues;
        this.prices = prices;
        this.writer = writer;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
    }

    /** The owner's venues with today's booking counts (owner home page). */
    public List<OwnedVenue> myVenues(long ownerId) {
        ZonedDateTime dayStart = LocalDate.now(clock).atStartOfDay(clock.getZone());
        return repo.venuesOf(ownerId, dayStart.toOffsetDateTime(), dayStart.plusDays(1).toOffsetDateTime(),
                OffsetDateTime.now(clock));
    }

    public VenueEditView info(long venueId) {
        return venues.get(venueId);
    }

    /** Basic info through the admin form, keeping the admin-only fields as they are. */
    private void updateInfo(long ownerId, long venueId, VenueForm form) {
        VenueEditView before = venues.get(venueId);
        VenueForm kept = new VenueForm(form.name(), form.address(), form.ward(), form.lat(), form.lng(), form.phone(),
                before.status(), before.chainSlug(), before.fanpageUrl(), form.minBookingMinutes(), form.dataVersion());
        venues.update(ownerId, venueId, kept);
    }

    public OwnerVenueData data(long venueId) {
        return tx.execute(s -> {
            VenueHead head = head(venueId);
            var active = prices.activePrice(venueId);
            return new OwnerVenueData(head.id(), head.slug(), head.name(), head.dataVersion(), head.onlineBooking(),
                    hours.list(venueId), repo.roomTypes(venueId), repo.rooms(venueId),
                    active.map(ActivePrice::draft).orElse(null), active.map(ActivePrice::origin).orElse(null),
                    active.map(ActivePrice::confirmedAt).orElse(null), prices.scheduledDates(venueId),
                    repo.awaitingCount(venueId));
        });
    }

    /**
     * The listing editor's save: checks every part, then in one transaction checks the version once and writes the
     * parts given (info, online booking switch, opening hours, rooms, price list), each audited on its own.
     * Rooms are written before the price list, which may refer to room types added in the same save.
     */
    public OwnerVenueData save(long ownerId, long venueId, ListingForm form) {
        List<HourRange> newHours = form.hours() == null ? null : checkedHours(form.hours());
        if (form.rooms() != null) {
            checkRooms(form.rooms());
        }
        tx.executeWithoutResult(s -> {
            if (form.info() != null) {
                updateInfo(ownerId, venueId, withVersion(form.info(), form.venueVersion()));
            } else {
                bump(venueId, form.venueVersion());
            }
            if (form.onlineBooking() != null) {
                boolean before = head(venueId).onlineBooking();
                if (before != form.onlineBooking()) {
                    repo.setOnlineBooking(venueId, form.onlineBooking());
                    audit.record(ownerId, "ONLINE_BOOKING_UPDATED", "venue", venueId, Map.of("on", before),
                            Map.of("on", form.onlineBooking()));
                }
            }
            if (newHours != null) {
                List<HourRange> before = hours.list(venueId);
                hours.replace(venueId, newHours);
                audit.record(ownerId, "OPENING_HOURS_UPDATED", "venue", venueId, Map.of("hours", before),
                        Map.of("hours", newHours));
            }
            if (form.rooms() != null) {
                writeRooms(ownerId, venueId, form.rooms());
            }
            if (form.priceList() != null) {
                LocalDate today = LocalDate.now(clock);
                PublishedPrice published = writer.publishPriceList(venueId, null, "OWNER", form.priceList(), today);
                audit.record(ownerId, "PRICE_LIST_PUBLISHED", "venue", venueId, null,
                        Map.of("origin", "OWNER", "priceListId", published.priceListId(), "supersededPriceListId",
                                String.valueOf(published.supersededId()), "rules", published.rules()));
            }
        });
        return data(venueId);
    }

    private static VenueForm withVersion(VenueForm f, int version) {
        return new VenueForm(f.name(), f.address(), f.ward(), f.lat(), f.lng(), f.phone(), f.status(), f.chainSlug(),
                f.fanpageUrl(), f.minBookingMinutes(), version);
    }

    private static List<HourRange> checkedHours(List<OpeningHourForm> form) {
        List<HourRange> ranges = form.stream().map(h -> new HourRange(h.weekday(), h.open(), h.close())).toList();
        List<String> problems = OpeningHoursRules.problems(ranges);
        if (!problems.isEmpty()) {
            throw ApiException.badRequest("OPENING_HOURS_INVALID", problems.getFirst()).withProperty("problems", problems);
        }
        return OpeningHoursRules.sorted(ranges);
    }

    // ------------------------------------------------------------------ rooms

    private static void checkRooms(RoomsPart form) {
        Set<String> typeKeys = new HashSet<>();
        for (RoomTypeForm t : form.roomTypes()) {
            if (!typeKeys.add(PriceRuleChecker.key(t.name()))) {
                throw ApiException.badRequest("ROOMS_INVALID", "Loại phòng \"" + t.name().strip() + "\" bị trùng tên");
            }
            if (t.maxCapacity() < t.minCapacity()) {
                throw ApiException.badRequest("ROOMS_INVALID",
                        t.name().strip() + ": số người tối đa phải lớn hơn hoặc bằng tối thiểu");
            }
        }
        Set<String> roomKeys = new HashSet<>();
        for (RoomForm r : form.rooms()) {
            if (!roomKeys.add(PriceRuleChecker.key(r.name()))) {
                throw ApiException.badRequest("ROOMS_INVALID", "Phòng \"" + r.name().strip() + "\" bị trùng tên");
            }
            if (!typeKeys.contains(PriceRuleChecker.key(r.roomType()))) {
                throw ApiException.badRequest("ROOMS_INVALID",
                        "Phòng \"" + r.name().strip() + "\" chọn loại phòng không có trong danh sách");
            }
        }
    }

    /**
     * Replaces room types and rooms. A missing room type is deleted only if no price rule or room uses it;
     * a missing room is deleted if it has no bookings, otherwise it is kept but stops taking bookings.
     */
    private void writeRooms(long ownerId, long venueId, RoomsPart form) {
        List<RoomTypeView> typesBefore = repo.roomTypes(venueId);
        List<RoomView> roomsBefore = repo.rooms(venueId);
        Map<Long, RoomTypeView> types = new HashMap<>();
        typesBefore.forEach(t -> types.put(t.id(), t));
        Map<Long, RoomView> rooms = new HashMap<>();
        roomsBefore.forEach(r -> rooms.put(r.id(), r));
        for (RoomTypeForm t : form.roomTypes()) {
            if (t.id() != null && !types.containsKey(t.id())) {
                throw ApiException.badRequest("ROOMS_INVALID", "Loại phòng không thuộc quán này");
            }
        }
        for (RoomForm r : form.rooms()) {
            if (r.id() != null && !rooms.containsKey(r.id())) {
                throw ApiException.badRequest("ROOMS_INVALID", "Phòng không thuộc quán này");
            }
        }

        repo.parkNames("room_types", venueId);
        repo.parkNames("rooms", venueId);
        Map<String, Long> typeIds = new LinkedHashMap<>();
        Set<Long> keptTypes = new HashSet<>();
        for (RoomTypeForm t : form.roomTypes()) {
            String name = t.name().strip();
            long id;
            if (t.id() != null) {
                id = t.id();
                repo.updateRoomType(id, name, t.minCapacity(), t.maxCapacity());
                keptTypes.add(id);
            } else {
                id = repo.insertRoomType(venueId, name, t.minCapacity(), t.maxCapacity());
            }
            typeIds.put(PriceRuleChecker.key(name), id);
        }
        Set<Long> keptRooms = new HashSet<>();
        for (RoomForm r : form.rooms()) {
            long typeId = typeIds.get(PriceRuleChecker.key(r.roomType()));
            if (r.id() != null) {
                repo.updateRoom(r.id(), typeId, r.name().strip(), r.active());
                keptRooms.add(r.id());
            } else {
                repo.insertRoom(venueId, typeId, r.name().strip(), r.active());
            }
        }
        for (RoomView old : roomsBefore) {
            if (!keptRooms.contains(old.id())) {
                if (old.hasBookings()) {
                    throw ApiException.conflict("ROOM_HAS_BOOKINGS", "Phòng \"" + old.name()
                            + "\" đã có lịch đặt nên không xóa được; hãy chuyển sang ngừng nhận khách");
                }
                repo.deleteRoom(old.id());
            }
        }
        for (RoomTypeView old : typesBefore) {
            if (!keptTypes.contains(old.id())) {
                if (old.inUse() && stillUsed(old.id(), venueId)) {
                    throw ApiException.conflict("ROOM_TYPE_IN_USE", "Loại phòng \"" + old.name()
                            + "\" đang có trong bảng giá hoặc có phòng; sửa bảng giá và phòng trước khi xóa");
                }
                repo.deleteRoomType(old.id());
            }
        }
        audit.record(ownerId, "ROOMS_UPDATED", "venue", venueId,
                Map.of("roomTypes", typesBefore, "rooms", roomsBefore),
                Map.of("roomTypes", repo.roomTypes(venueId), "rooms", repo.rooms(venueId)));
    }

    /** Room type still referenced after this save (price rules of any list, or remaining rooms). */
    private boolean stillUsed(long typeId, long venueId) {
        return repo.roomTypes(venueId).stream().anyMatch(t -> t.id() == typeId && t.inUse());
    }

    // ------------------------------------------------------------------ helpers

    private VenueHead head(long venueId) {
        VenueHead head = repo.head(venueId)
                .orElseThrow(() -> ApiException.notFound("VENUE_NOT_FOUND", "Không tìm thấy quán"));
        if ("MERGED".equals(head.status())) {
            throw ApiException.conflict("VENUE_MERGED", "Quán đã được gộp vào quán khác");
        }
        return head;
    }

    private void bump(long venueId, int expected) {
        head(venueId);
        if (!repo.bumpIfVersion(venueId, expected)) {
            throw versionConflict();
        }
    }

    private static ApiException versionConflict() {
        return ApiException.conflict("VENUE_VERSION_CONFLICT", "Dữ liệu quán vừa thay đổi, vui lòng tải lại trang");
    }
}
