package vn.musicbox.owner.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import vn.musicbox.owner.dto.OwnerDtos.HourView;
import vn.musicbox.owner.dto.OwnerDtos.OpeningHourForm;
import vn.musicbox.owner.dto.OwnerDtos.OpeningHoursForm;
import vn.musicbox.owner.dto.OwnerDtos.OwnerVenueData;
import vn.musicbox.owner.dto.OwnerDtos.PriceListForm;
import vn.musicbox.owner.dto.OwnerDtos.RoomForm;
import vn.musicbox.owner.dto.OwnerDtos.RoomTypeForm;
import vn.musicbox.owner.dto.OwnerDtos.RoomTypeView;
import vn.musicbox.owner.dto.OwnerDtos.RoomView;
import vn.musicbox.owner.dto.OwnerDtos.RoomsForm;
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
import vn.musicbox.venue.service.VenueAdminService;

/**
 * Owner portal: the owner's changes are published immediately (no review), version-checked and audited.
 * Status, chain and fanpage stay admin-only.
 */
@Service
public class OwnerVenueService {

    private static final int DAY = 24 * 60;
    private static final int WEEK = 7 * DAY;

    private final OwnerVenueRepository repo;
    private final VenueAdminService venues;
    private final PriceReadRepository prices;
    private final OfficialWriter writer;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    public OwnerVenueService(OwnerVenueRepository repo, VenueAdminService venues, PriceReadRepository prices,
            OfficialWriter writer, AuditService audit, TransactionTemplate tx, Clock clock) {
        this.repo = repo;
        this.venues = venues;
        this.prices = prices;
        this.writer = writer;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
    }

    public VenueEditView info(long venueId) {
        return venues.get(venueId);
    }

    /** Basic info through the admin form, keeping the admin-only fields as they are. */
    public VenueEditView updateInfo(long ownerId, long venueId, VenueForm form) {
        VenueEditView before = venues.get(venueId);
        VenueForm kept = new VenueForm(form.name(), form.address(), form.ward(), form.lat(), form.lng(), form.phone(),
                before.status(), before.chainSlug(), before.fanpageUrl(), form.minBookingMinutes(), form.dataVersion());
        return venues.update(ownerId, venueId, kept);
    }

    public OwnerVenueData data(long venueId) {
        return tx.execute(s -> {
            VenueHead head = head(venueId);
            var active = prices.activePrice(venueId);
            return new OwnerVenueData(head.id(), head.slug(), head.name(), head.dataVersion(), repo.hours(venueId),
                    repo.roomTypes(venueId), repo.rooms(venueId), active.map(ActivePrice::draft).orElse(null),
                    active.map(ActivePrice::origin).orElse(null), active.map(ActivePrice::confirmedAt).orElse(null),
                    repo.awaitingCount(venueId));
        });
    }

    // ------------------------------------------------------------------ opening hours

    public OwnerVenueData updateHours(long ownerId, long venueId, OpeningHoursForm form) {
        List<HourView> hours = form.hours().stream()
                .map(h -> new HourView(h.weekday(), h.open(), h.close()))
                .sorted(Comparator.comparingInt(HourView::weekday).thenComparing(HourView::open))
                .toList();
        List<String> problems = hourProblems(form.hours());
        if (!problems.isEmpty()) {
            throw ApiException.badRequest("OPENING_HOURS_INVALID", problems.getFirst()).withProperty("problems", problems);
        }
        tx.executeWithoutResult(s -> {
            List<HourView> before = repo.hours(venueId);
            bump(venueId, form.venueVersion());
            repo.replaceHours(venueId, hours);
            audit.record(ownerId, "OPENING_HOURS_UPDATED", "venue", venueId, Map.of("hours", before),
                    Map.of("hours", hours));
        });
        return data(venueId);
    }

    /**
     * A range belongs to its start day; close <= open runs past midnight, 00:00 - 00:00 is 24 hours.
     * Ranges may not overlap on the weekly timeline (Sunday overnight wraps to Monday).
     */
    static List<String> hourProblems(List<OpeningHourForm> hours) {
        record Span(int from, int to, OpeningHourForm h) {
        }
        List<String> problems = new ArrayList<>();
        List<Span> spans = new ArrayList<>();
        for (OpeningHourForm h : hours) {
            LocalTime open = LocalTime.parse(h.open());
            LocalTime close = LocalTime.parse(h.close());
            int o = open.getHour() * 60 + open.getMinute();
            int c = close.getHour() * 60 + close.getMinute();
            if (o == c && o != 0) {
                problems.add(label(h) + ": giờ mở trùng giờ đóng (mở cả ngày thì nhập 00:00 – 00:00)");
                continue;
            }
            int length = c > o ? c - o : c - o + DAY;
            int from = (h.weekday() - 1) * DAY + o;
            spans.add(new Span(from, from + length, h));
        }
        spans.sort(Comparator.comparingInt(Span::from));
        for (int i = 0; i < spans.size(); i++) {
            for (int j = i + 1; j < spans.size(); j++) {
                Span a = spans.get(i);
                Span b = spans.get(j);
                boolean overlap = intersects(a.from(), a.to(), b.from(), b.to())
                        || intersects(a.from() + WEEK, a.to() + WEEK, b.from(), b.to())
                        || intersects(a.from(), a.to(), b.from() + WEEK, b.to() + WEEK);
                if (overlap) {
                    problems.add(label(a.h()) + " chồng lên " + label(b.h()));
                }
            }
        }
        return problems;
    }

    private static boolean intersects(int aFrom, int aTo, int bFrom, int bTo) {
        return aFrom < bTo && bFrom < aTo;
    }

    private static String label(OpeningHourForm h) {
        String day = h.weekday() == 7 ? "Chủ nhật" : "Thứ " + (h.weekday() + 1);
        return day + " " + h.open() + " – " + h.close();
    }

    // ------------------------------------------------------------------ rooms

    /**
     * Replaces room types and rooms. A missing room type is deleted only if no price rule or room uses it;
     * a missing room is deleted if it has no bookings, otherwise it is kept but stops taking bookings.
     */
    public OwnerVenueData updateRooms(long ownerId, long venueId, RoomsForm form) {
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
        tx.executeWithoutResult(s -> {
            List<RoomTypeView> typesBefore = repo.roomTypes(venueId);
            List<RoomView> roomsBefore = repo.rooms(venueId);
            bump(venueId, form.venueVersion());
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
        });
        return data(venueId);
    }

    /** Room type still referenced after this save (price rules of any list, or remaining rooms). */
    private boolean stillUsed(long typeId, long venueId) {
        return repo.roomTypes(venueId).stream().anyMatch(t -> t.id() == typeId && t.inUse());
    }

    // ------------------------------------------------------------------ price list

    /** Owner-entered price list: replaces the active one with origin OWNER, confirmed today. */
    public OwnerVenueData updatePriceList(long ownerId, long venueId, PriceListForm form) {
        tx.executeWithoutResult(s -> {
            bump(venueId, form.venueVersion());
            LocalDate today = LocalDate.now(clock);
            PublishedPrice published = writer.publishPriceList(venueId, null, "OWNER", form.draft(), today);
            audit.record(ownerId, "PRICE_LIST_PUBLISHED", "venue", venueId, null,
                    Map.of("origin", "OWNER", "priceListId", published.priceListId(), "supersededPriceListId",
                            String.valueOf(published.supersededId()), "rules", published.rules()));
        });
        return data(venueId);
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
