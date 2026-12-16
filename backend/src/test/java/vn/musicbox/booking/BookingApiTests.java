package vn.musicbox.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;

import vn.musicbox.ApiIntegrationTest;
import vn.musicbox.MutableClock;
import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.review.service.OfficialWriter;

/** Availability, booking, owner actions, Web Push subscriptions and Telegram link codes (API server). */
@ApiIntegrationTest
class BookingApiTests {

    // 2026-12-10 is a Thursday; the venue is open 09:00 - 02:00 every day
    private static final String DAY = "2026-12-10";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    OfficialWriter writer;

    @Autowired
    TransactionTemplate tx;

    private final List<Long> venues = new ArrayList<>();
    private final List<Long> users = new ArrayList<>();
    private User owner;
    private TestVenue venue;

    @BeforeEach
    void setUp() throws Exception {
        clock.set(LocalDateTime.of(2026, 12, 10, 10, 0));
        owner = user(null);
        venue = venue(owner.id);
    }

    @AfterEach
    void cleanUp() {
        clock.reset();
        if (!venues.isEmpty()) {
            String ids = venues.stream().map(String::valueOf).collect(Collectors.joining(","));
            jdbc.sql("DELETE FROM bookings WHERE room_id IN (SELECT id FROM rooms WHERE venue_id IN (" + ids + "))")
                    .update();
            jdbc.sql("DELETE FROM price_lists WHERE venue_id IN (" + ids + ")").update();
            jdbc.sql("DELETE FROM venues WHERE id IN (" + ids + ")").update();
        }
        if (!users.isEmpty()) {
            String ids = users.stream().map(String::valueOf).collect(Collectors.joining(","));
            jdbc.sql("DELETE FROM notifications WHERE user_id IN (" + ids + ")").update();
            jdbc.sql("DELETE FROM push_subscriptions WHERE user_id IN (" + ids + ")").update();
        }
        jdbc.sql("DELETE FROM jobs WHERE type = 'send_notification'").update();
        venues.clear();
        users.clear();
    }

    // ---------------------------------------------------------------- availability and price

    @Test
    void availabilityIsAGridWithoutCustomerData() throws Exception {
        User customer = user("0912345678");
        book(customer, venue.room1, DAY + "T19:00:00+07:00", 120).andExpect(status().isCreated());

        String body = mvc.perform(get("/api/venues/" + venue.slug + "/availability").param("date", DAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookable").value(true))
                .andExpect(jsonPath("$.minBookingMinutes").value(60))
                .andExpect(jsonPath("$.columns", hasSize(17)))                 // 09:00 .. 01:00
                .andExpect(jsonPath("$.columns[0]").value("2026-12-10T09:00:00+07:00"))
                .andExpect(jsonPath("$.rooms[0].name").value("Phòng 1"))
                .andExpect(jsonPath("$.rooms[0].cells[0].status").value("PAST"))
                .andExpect(jsonPath("$.rooms[0].cells[1].status").value("FREE"))        // 10:00 = now, still bookable
                .andExpect(jsonPath("$.rooms[0].cells[10].status").value("BUSY"))      // 19:00
                .andExpect(jsonPath("$.rooms[0].cells[10].prices[1]").value(50000))
                .andExpect(jsonPath("$.rooms[1].cells[10].status").value("FREE"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("0912345678").doesNotContain(customer.email);

        // a venue without an owner shows its grid but takes no bookings
        TestVenue orphan = venue(null);
        mvc.perform(get("/api/venues/" + orphan.slug + "/availability").param("date", DAY))
                .andExpect(jsonPath("$.bookable").value(false))
                .andExpect(jsonPath("$.reason").exists());
        mvc.perform(get("/api/venues/" + venue.slug + "/availability").param("date", "2027-03-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DATE_OUT_OF_RANGE"));
    }

    // ---------------------------------------------------------------- customer

    @Test
    void bookingIsPricedHeldForFifteenMinutesAndTheOwnerIsNotified() throws Exception {
        User customer = user("0912345678");
        long id = bookedId(book(customer, venue.room1, DAY + "T17:00:00+07:00", 120)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].priceTotal").value(90000))
                .andExpect(jsonPath("$[0].priceDetail", hasSize(2)))
                .andExpect(jsonPath("$[0].priceDetail[0].from").value("17:00"))
                .andExpect(jsonPath("$[0].priceDetail[0].pricePerHour").value(40000))
                .andExpect(jsonPath("$[0].priceDetail[1].amount").value(50000))
                .andExpect(jsonPath("$[0].expiresAt").value("2026-12-10T10:15:00+07:00"))
                .andExpect(jsonPath("$[0].contactPhone").value("0912345678"))
                .andExpect(jsonPath("$[0].requestId").isNotEmpty()));
        assertThat(jdbc.sql("SELECT price_detail ->> 0 FROM bookings WHERE id = ?").param(id).query(String.class)
                .single()).contains("\"price_per_hour\": 40000");

        Map<String, Object> n = lastNotification(owner.id);
        assertThat(n.get("type")).isEqualTo("NEW_BOOKING");
        assertThat((String) n.get("content")).contains("Phòng 1 (Couple box), 17:00–19:00 ngày 10/12")
                .contains("90.000đ").contains("0912345678");
        assertThat(n.get("link")).isEqualTo("/owner/venues/" + venue.id + "/schedule?date=" + DAY);
        assertThat(jdbc.sql("SELECT count(*) FROM jobs WHERE type = 'send_notification' AND payload ->> 'notificationId' = ?")
                .param(String.valueOf(n.get("id"))).query(Long.class).single()).isEqualTo(1);

        mvc.perform(as(customer, get("/api/me/bookings")))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].venueName").value("Quán " + venue.slug))
                .andExpect(jsonPath("$[0].venueAddress").value("1 Phố Thử, Hà Nội"));

        // owner home: today's and pending bookings, rooms taking guests
        mvc.perform(as(owner, get("/api/owner/venues")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(venue.id))
                .andExpect(jsonPath("$[0].address").value("1 Phố Thử, Hà Nội"))
                .andExpect(jsonPath("$[0].todayBookings").value(1))
                .andExpect(jsonPath("$[0].pendingBookings").value(1))
                .andExpect(jsonPath("$[0].activeRooms").value(2))
                .andExpect(jsonPath("$[0].totalRooms").value(2));
        mvc.perform(get("/api/venues/" + venue.slug))
                .andExpect(jsonPath("$.roomTypes[0].rooms").value(2));

        clock.set(LocalDateTime.of(2026, 12, 10, 10, 20));      // hold expired: neither today's nor pending
        mvc.perform(as(owner, get("/api/owner/venues")))
                .andExpect(jsonPath("$[0].todayBookings").value(0))
                .andExpect(jsonPath("$[0].pendingBookings").value(0));
    }

    @Test
    void twoCustomersBookingTheSameSlotAtOnceOnlyOneWins() throws Exception {
        User a = user("0911111111");
        User b = user("0922222222");
        List<Integer> statuses = parallel(
                () -> book(a, venue.room1, DAY + "T20:00:00+07:00", 120).andReturn().getResponse().getStatus(),
                () -> book(b, venue.room1, DAY + "T21:00:00+07:00", 60).andReturn().getResponse().getStatus());
        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(jdbc.sql("SELECT count(*) FROM bookings WHERE room_id = ?").param(venue.room1).query(Long.class)
                .single()).isEqualTo(1);

        // the loser sees SLOT_TAKEN when trying again
        User loser = statuses.get(0) == 409 ? a : b;
        book(loser, venue.room1, DAY + "T21:00:00+07:00", 60)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SLOT_TAKEN"));
    }

    @Test
    void atMostTwoPendingBookingsPerCustomerEvenInParallel() throws Exception {
        User customer = user("0912345678");
        List<Integer> statuses = parallel(
                () -> book(customer, venue.room1, DAY + "T12:00:00+07:00", 60).andReturn().getResponse().getStatus(),
                () -> book(customer, venue.room1, DAY + "T14:00:00+07:00", 60).andReturn().getResponse().getStatus(),
                () -> book(customer, venue.room2, DAY + "T16:00:00+07:00", 60).andReturn().getResponse().getStatus());
        assertThat(statuses).containsExactlyInAnyOrder(201, 201, 409);
        book(customer, venue.room2, DAY + "T20:00:00+07:00", 60)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TOO_MANY_PENDING"));
    }

    @Test
    void invalidRequestsAreRefused() throws Exception {
        User customer = user("0912345678");
        expectCode(book(customer, venue.room1, "2026-12-11T07:00:00+07:00", 60), 400, "OUTSIDE_OPENING_HOURS");
        expectCode(book(customer, venue.room1, DAY + "T01:00:00+07:00", 120), 400, "START_IN_PAST");
        expectCode(book(customer, venue.room1, "2026-12-11T01:30:00+07:00", 60), 400, "OUTSIDE_OPENING_HOURS");
        expectCode(book(customer, venue.room1, DAY + "T19:00:00+07:00", 30), 400, "BELOW_MIN_BOOKING");
        expectCode(book(customer, venue.room1, DAY + "T19:15:00+07:00", 60), 400, "INVALID_START");
        expectCode(book(customer, venue.room1, DAY + "T19:00:00+07:00", 75), 400, "INVALID_DURATION");
        expectCode(book(customer, venue.room1, "2027-02-10T19:00:00+07:00", 60), 400, "TOO_FAR_AHEAD");
        expectCode(book(user(null), venue.room1, DAY + "T19:00:00+07:00", 60), 400, "PHONE_REQUIRED");
        TestVenue orphan = venue(null);
        expectCode(book(customer, orphan.room1, DAY + "T19:00:00+07:00", 60), 409, "BOOKING_UNAVAILABLE");
        // past midnight of the business day is fine
        book(customer, venue.room1, "2026-12-11T00:00:00+07:00", 120).andExpect(status().isCreated());
        mvc.perform(json(post("/api/bookings"), "{}")).andExpect(status().isUnauthorized());
    }

    @Test
    void severalRoomsAreOneRequestNotifiedOnceAndCountedOnce() throws Exception {
        User customer = user("0912345678");
        String body = bookRooms(customer, item(venue.room2, DAY + "T20:00:00+07:00", 120),
                item(venue.room1, DAY + "T19:00:00+07:00", 60))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].roomName").value("Phòng 1"))      // grid order
                .andExpect(jsonPath("$[1].roomName").value("Phòng 2"))
                .andExpect(jsonPath("$[1].priceTotal").value(100000))
                .andReturn().getResponse().getContentAsString();
        String request = JsonPath.read(body, "$[0].requestId");
        assertThat((String) JsonPath.read(body, "$[1].requestId")).isEqualTo(request);

        assertThat(count(owner.id, "NEW_BOOKING")).isEqualTo(1);
        assertThat((String) lastNotification(owner.id).get("content"))
                .contains("Phòng 1 (Couple box) 19:00–20:00, Phòng 2 (Couple box) 20:00–22:00 ngày 10/12")
                .contains("150.000đ");

        // two rooms are one pending request: one more is allowed, a third is not
        book(customer, venue.room1, DAY + "T12:00:00+07:00", 60).andExpect(status().isCreated());
        expectCode(book(customer, venue.room1, DAY + "T14:00:00+07:00", 60), 409, "TOO_MANY_PENDING");

        long first = ((Number) JsonPath.read(body, "$[0].id")).longValue();
        mvc.perform(as(customer, post(ownerPath("bookings/" + first + "/confirm-request"))))
                .andExpect(status().isForbidden());
        mvc.perform(as(owner, post(ownerPath("bookings/" + first + "/confirm-request"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$[1].status").value("CONFIRMED"));
        assertThat(count(customer.id, "BOOKING_CONFIRMED")).isEqualTo(1);
        assertThat((String) lastNotification(customer.id).get("content")).contains("Phòng 1").contains("Phòng 2")
                .contains("150.000đ");
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE entity_type = 'booking' AND action = 'BOOKING_CONFIRMED' AND entity_id IN (SELECT id FROM bookings WHERE request_id = CAST(? AS uuid))")
                .param(request).query(Long.class).single()).isEqualTo(2);
        expectCode(mvc.perform(as(owner, post(ownerPath("bookings/" + first + "/confirm-request")))), 409, "NOT_PENDING");
    }

    @Test
    void ownerRejectsAWholeRequest() throws Exception {
        User customer = user("0912345678");
        long first = bookedId(bookRooms(customer, item(venue.room1, DAY + "T19:00:00+07:00", 60),
                item(venue.room2, DAY + "T19:00:00+07:00", 60)));
        mvc.perform(as(owner, post(ownerPath("bookings/" + first + "/reject-request"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].cancelReason", org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is("OWNER_REJECTED"))));
        assertThat(count(customer.id, "BOOKING_CANCELLED")).isEqualTo(1);
    }

    @Test
    void aRequestIsAllOrNothingAndHoldsOneVenueOneDayDistinctRooms() throws Exception {
        User customer = user("0912345678");
        book(user("0922222222"), venue.room2, DAY + "T20:00:00+07:00", 60).andExpect(status().isCreated());

        MvcResult taken = bookRooms(customer, item(venue.room1, DAY + "T19:00:00+07:00", 60),
                item(venue.room2, DAY + "T20:00:00+07:00", 60)).andReturn();
        assertThat(taken.getResponse().getStatus()).isEqualTo(409);
        assertThat(taken.getResponse().getContentAsString()).contains("SLOT_TAKEN").contains("Phòng 2 vừa có người đặt");
        assertThat(jdbc.sql("SELECT count(*) FROM bookings WHERE user_id = ?").param(customer.id).query(Long.class)
                .single()).isZero();

        expectCode(bookRooms(customer, item(venue.room1, DAY + "T19:00:00+07:00", 60),
                item(venue.room1, DAY + "T21:00:00+07:00", 60)), 400, "DUPLICATE_ROOM");
        expectCode(bookRooms(customer, item(venue.room1, DAY + "T19:00:00+07:00", 60),
                item(venue(owner.id).room1, DAY + "T19:00:00+07:00", 60)), 400, "ROOMS_DIFFERENT_VENUE");
        expectCode(bookRooms(customer, item(venue.room1, DAY + "T19:00:00+07:00", 60),
                item(venue.room2, "2026-12-11T19:00:00+07:00", 60)), 400, "ROOMS_DIFFERENT_DAY");
        // past midnight still belongs to the business day
        bookRooms(customer, item(venue.room1, DAY + "T23:00:00+07:00", 60),
                item(venue.room2, "2026-12-11T00:30:00+07:00", 60)).andExpect(status().isCreated());
        bookRooms(customer).andExpect(status().isBadRequest());
    }

    @Test
    void customerCancelsAndTheOwnerIsTold() throws Exception {
        User customer = user("0912345678");
        long id = bookedId(book(customer, venue.room1, DAY + "T19:00:00+07:00", 60));
        mvc.perform(as(user("0933333333"), post("/api/me/bookings/" + id + "/cancel")))
                .andExpect(status().isNotFound());
        mvc.perform(as(customer, post("/api/me/bookings/" + id + "/cancel")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("CUSTOMER_CANCELLED"));
        assertThat((String) lastNotification(owner.id).get("content")).contains("đã hủy đơn Phòng 1");
        expectCode(mvc.perform(as(customer, post("/api/me/bookings/" + id + "/cancel"))), 409, "CANNOT_CANCEL");
        // the slot is free again
        book(customer, venue.room1, DAY + "T19:00:00+07:00", 60).andExpect(status().isCreated());
    }

    @Test
    void groupSizeAndCancelReasonReachTheOwnerAndPendingIsShownInTheAppOnly() throws Exception {
        User customer = user("0912345678");
        String body = mvc.perform(as(customer, json(post("/api/bookings"), "{\"items\": [" + item(venue.room1,
                DAY + "T19:00:00+07:00", 60) + "], \"partySize\": 3}")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[0].partySize").value(3))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$[0].id")).longValue();

        Map<String, Object> pending = lastNotification(customer.id);
        assertThat(pending.get("type")).isEqualTo("BOOKING_PENDING");
        assertThat((String) pending.get("content")).contains("giữ chỗ cho bạn đến 10:15");
        assertThat(jdbc.sql("SELECT count(*) FROM jobs WHERE type = 'send_notification' AND payload ->> 'notificationId' = ?")
                .param(String.valueOf(pending.get("id"))).query(Long.class).single()).isZero();

        mvc.perform(as(owner, get(ownerPath("schedule?date=" + DAY))))
                .andExpect(jsonPath("$.bookings[0].partySize").value(3));
        mvc.perform(as(customer, json(post("/api/me/bookings/" + id + "/cancel"), "{\"reason\": \"Đổi kế hoạch\"}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelNote").value("Đổi kế hoạch"));
        mvc.perform(as(customer, json(post("/api/me/bookings/" + id + "/cancel"), "{\"reason\": \"%s\"}"
                .formatted("x".repeat(201))))).andExpect(status().isBadRequest());
    }

    @Test
    void anExpiredHoldNoLongerBlocksTheSlot() throws Exception {
        User first = user("0911111111");
        long id = bookedId(book(first, venue.room1, DAY + "T19:00:00+07:00", 60));
        clock.set(LocalDateTime.of(2026, 12, 10, 10, 16));
        book(user("0922222222"), venue.room1, DAY + "T19:00:00+07:00", 60).andExpect(status().isCreated());
        assertThat(jdbc.sql("SELECT status || ':' || cancel_reason FROM bookings WHERE id = ?").param(id)
                .query(String.class).single()).isEqualTo("CANCELLED:EXPIRED");
        assertThat((String) lastNotification(first.id).get("content")).contains("đã tự hủy");
    }

    // ---------------------------------------------------------------- owner

    @Test
    void ownerConfirmsRejectsAndCancelsWithAuditAndNotices() throws Exception {
        User customer = user("0912345678");
        long a = bookedId(book(customer, venue.room1, DAY + "T19:00:00+07:00", 60));
        long b = bookedId(book(customer, venue.room2, DAY + "T19:00:00+07:00", 60));

        mvc.perform(as(customer, get("/api/owner/venues/" + venue.id + "/schedule").param("date", DAY)))
                .andExpect(status().isForbidden());
        mvc.perform(as(owner, get("/api/owner/venues/" + venue.id + "/schedule").param("date", DAY)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings", hasSize(2)))
                .andExpect(jsonPath("$.bookings[0].contactPhone").value("0912345678"))
                .andExpect(jsonPath("$.bookings[0].customerName").value("Người Thử"))
                .andExpect(jsonPath("$.grid.rooms[0].cells[10].status").value("BUSY"));

        mvc.perform(as(owner, post(ownerPath("bookings/" + a + "/confirm-request"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("CONFIRMED"));
        assertThat(lastNotification(customer.id).get("type")).isEqualTo("BOOKING_CONFIRMED");
        expectCode(mvc.perform(as(owner, post(ownerPath("bookings/" + a + "/confirm-request")))), 409, "NOT_PENDING");

        mvc.perform(as(owner, post(ownerPath("bookings/" + b + "/reject-request"))))
                .andExpect(jsonPath("$[0].cancelReason").value("OWNER_REJECTED"));
        assertThat((String) lastNotification(customer.id).get("content")).contains("đã từ chối");

        mvc.perform(as(owner, post(ownerPath("bookings/" + a + "/cancel"))))
                .andExpect(jsonPath("$.cancelReason").value("OWNER_CANCELLED"));
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE entity_type = 'booking' AND entity_id IN (?, ?)")
                .params(a, b).query(Long.class).single()).isEqualTo(3);

        // confirming after the hold ran out
        long c = bookedId(book(customer, venue.room1, DAY + "T21:00:00+07:00", 60));
        clock.set(LocalDateTime.of(2026, 12, 10, 10, 15));
        expectCode(mvc.perform(as(owner, post(ownerPath("bookings/" + c + "/confirm-request")))), 409, "BOOKING_EXPIRED");

        // another venue's booking id is not found through this venue
        TestVenue other = venue(owner.id);
        mvc.perform(as(owner, post("/api/owner/venues/" + other.id + "/bookings/" + c + "/confirm-request")))
                .andExpect(status().isNotFound());
    }

    /** The status change and the customer's notice are one transaction: without the notice nothing changes. */
    @Test
    void aRequestStaysPendingWhenTheCustomerCannotBeNotified() throws Exception {
        long id = bookedId(book(user("0912345678"), venue.room1, DAY + "T19:00:00+07:00", 60));
        jdbc.sql("ALTER TABLE notifications ADD CONSTRAINT test_no_notice CHECK (type <> 'BOOKING_CONFIRMED') NOT VALID")
                .update();
        try {
            mvc.perform(as(owner, post(ownerPath("bookings/" + id + "/confirm-request"))))
                    .andExpect(status().isInternalServerError());
        } finally {
            jdbc.sql("ALTER TABLE notifications DROP CONSTRAINT test_no_notice").update();
        }
        assertThat(jdbc.sql("SELECT status FROM bookings WHERE id = ?").param(id).query(String.class).single())
                .isEqualTo("PENDING");
        mvc.perform(as(owner, post(ownerPath("bookings/" + id + "/confirm-request")))).andExpect(status().isOk());
    }

    @Test
    void aSlotWithoutAPriceIsClosedToCustomersButNotToTheOwner() throws Exception {
        jdbc.sql("""
                UPDATE price_rules SET end_time = '16:30' WHERE end_time = '18:00'
                AND price_list_id IN (SELECT id FROM price_lists WHERE venue_id = ?)""").param(venue.id).update();
        mvc.perform(get("/api/venues/" + venue.slug + "/availability").param("date", DAY))
                .andExpect(jsonPath("$.rooms[0].cells[7].halves[0]").value("FREE"))         // 16:00
                .andExpect(jsonPath("$.rooms[0].cells[7].halves[1]").value("CLOSED"))
                .andExpect(jsonPath("$.rooms[0].cells[7].prices[0]").value(40000))
                .andExpect(jsonPath("$.rooms[0].cells[7].prices[1]").value(nullValue()));
        mvc.perform(as(owner, get(ownerPath("schedule?date=" + DAY))))
                .andExpect(jsonPath("$.grid.rooms[0].cells[7].halves[1]").value("FREE"));
    }

    @Test
    void ownerSeesTheDayAcrossVenuesAndChecksCustomersIn() throws Exception {
        User customer = user("0912345678");
        TestVenue second = venue(owner.id);
        long a = bookedId(book(customer, venue.room1, DAY + "T19:00:00+07:00", 60));
        long b = bookedId(book(customer, second.room1, DAY + "T20:00:00+07:00", 60));
        mvc.perform(as(owner, json(post(ownerPath("bookings")), """
                {"roomId": %d, "kind": "BLOCK", "start": "%sT12:00:00+07:00", "minutes": 60}"""
                .formatted(venue.room2, DAY)))).andExpect(status().isCreated());

        mvc.perform(as(owner, get("/api/owner/bookings").param("date", DAY)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(a))
                .andExpect(jsonPath("$[1].venueId").value(second.id))
                .andExpect(jsonPath("$[0].contactPhone").value("0912345678"));
        mvc.perform(as(customer, get("/api/owner/bookings").param("date", DAY))).andExpect(jsonPath("$", hasSize(0)));

        expectCode(mvc.perform(as(owner, post(ownerPath("bookings/" + a + "/check-in")))), 409, "CANNOT_CHECK_IN");
        mvc.perform(as(owner, post(ownerPath("bookings/" + a + "/confirm-request")))).andExpect(status().isOk());
        expectCode(mvc.perform(as(owner, post(ownerPath("bookings/" + a + "/check-in")))), 409,
                "CHECK_IN_OUT_OF_TIME");
        clock.set(LocalDateTime.of(2026, 12, 10, 18, 35));
        mvc.perform(as(owner, post(ownerPath("bookings/" + a + "/check-in"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkedInAt").value("2026-12-10T18:35:00+07:00"));
        expectCode(mvc.perform(as(owner, post(ownerPath("bookings/" + a + "/check-in")))), 409, "ALREADY_CHECKED_IN");
        mvc.perform(as(owner, post(ownerPath("bookings/" + b + "/check-in")))).andExpect(status().isNotFound());
    }

    @Test
    void walkInsAndBlocksHoldTheRoomAndExtensionsCannotOverlap() throws Exception {
        String walkIn = mvc.perform(as(owner, json(post(ownerPath("bookings")), """
                {"roomId": %d, "start": "%sT19:00:00+07:00", "minutes": 120, "kind": "WALK_IN",
                 "contactName": "  Anh Minh ", "contactPhone": "0912000111"}"""
                .formatted(venue.room1, DAY))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.priceTotal").value(100000))
                .andExpect(jsonPath("$.customerName").value("Anh Minh"))
                .andExpect(jsonPath("$.contactPhone").value("0912000111"))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(as(owner, json(post(ownerPath("bookings")), """
                {"roomId": %d, "start": "%sT12:00:00+07:00", "minutes": 60, "kind": "BLOCK", "contactName": "Bỏ qua"}"""
                .formatted(venue.room1, DAY))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.priceTotal").value(nullValue()))
                .andExpect(jsonPath("$.customerName").value(nullValue()));

        User customer = user("0912345678");
        expectCode(book(customer, venue.room1, DAY + "T20:00:00+07:00", 60), 409, "SLOT_TAKEN");
        expectCode(book(customer, venue.room1, DAY + "T12:00:00+07:00", 60), 409, "SLOT_TAKEN");
        long online = bookedId(book(customer, venue.room1, DAY + "T21:00:00+07:00", 60));

        expectCode(mvc.perform(as(owner, json(post(ownerPath("bookings/" + id(walkIn) + "/extend")),
                "{\"minutes\": 30}"))), 409, "SLOT_TAKEN");
        mvc.perform(as(owner, json(post(ownerPath("bookings/" + online + "/extend")), "{\"minutes\": 60}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.end").value("2026-12-10T23:00:00+07:00"))
                .andExpect(jsonPath("$.priceTotal").value(100000));
        assertThat((String) lastNotification(customer.id).get("content")).contains("gia hạn");
        expectCode(mvc.perform(as(owner, json(post(ownerPath("bookings/" + online + "/extend")),
                "{\"minutes\": 240}"))), 400, "OUTSIDE_OPENING_HOURS");
    }

    @Test
    void ownerCanDecideEachRoomSeparately() throws Exception {
        User buyer = user("0912345678");
        String body = bookRooms(buyer, item(venue.room1, DAY + "T19:00:00+07:00", 60),
                item(venue.room2, DAY + "T19:00:00+07:00", 60)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long first = ((Number) JsonPath.read(body, "$[0].id")).longValue();
        long second = ((Number) JsonPath.read(body, "$[1].id")).longValue();
        mvc.perform(as(owner, post(ownerPath("bookings/" + first + "/confirm"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(jdbc.sql("SELECT status FROM bookings WHERE id = ?").param(second)
                .query(String.class).single()).isEqualTo("PENDING");
        mvc.perform(as(owner, post(ownerPath("bookings/" + second + "/reject"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cancelReason").value("OWNER_REJECTED"));
        expectCode(mvc.perform(as(owner, post(ownerPath("bookings/" + first + "/reject")))), 409, "NOT_PENDING");
    }

    private void publish(int day, int rate) {
        var draft = new PriceDraft(LocalDate.of(2026, 12, day),
                List.of(new PriceDraft.RoomTypeDraft("Couple box", 2, 4)),
                List.of(new PriceDraft.RuleDraft("Couple box",
                        List.of(1, 2, 3, 4, 5, 6, 7), "09:00", "02:00", rate, false)), null, null);
        tx.execute(s -> writer.publishPriceList(venue.id, null, "OWNER", draft, LocalDate.parse(DAY)));
    }

    @Test
    void extensionRetainsOriginalLinesAndTariffId() throws Exception {
        User buyer = user("0912345678");
        long id = bookedId(book(buyer, venue.room1, DAY + "T19:00:00+07:00", 60));
        publish(10, 80000);
        mvc.perform(as(owner, json(post(ownerPath("bookings/" + id + "/extend")), "{\"minutes\":60}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priceTotal").value(130000))
                .andExpect(jsonPath("$.priceDetail[0].amount").value(50000))
                .andExpect(jsonPath("$.priceDetail[1].amount").value(80000));
        assertThat(jdbc.sql("""
                SELECT price_list_id = (price_detail->0->>'price_list_id')::bigint
                   AND price_list_id <> (price_detail->1->>'price_list_id')::bigint
                FROM bookings WHERE id = ?
                """).param(id).query(Boolean.class).single()).isTrue();
    }

    @Test
    void scheduledListChangesAtMidnightForPricesSearchAndGrid() throws Exception {
        publish(11, 90000);
        publish(11, 80000);
        mvc.perform(get("/api/venues/" + venue.slug)).andExpect(jsonPath("$.priceList.effectiveFrom").value("2026-10-01"));
        mvc.perform(get("/api/venues/" + venue.slug + "/availability?date=" + DAY))
                .andExpect(jsonPath("$.rooms[0].cells[14].prices[0]").value(50000))
                .andExpect(jsonPath("$.rooms[0].cells[15].prices[0]").value(80000));
        assertThat(matches("23:00", "01:00", 60000)).isFalse();
        assertThat(matches("23:00", "01:00", 80000)).isTrue();
        book(user("0912345678"), venue.room1, DAY + "T23:00:00+07:00", 120)
                .andExpect(status().isCreated()).andExpect(jsonPath("$[0].priceTotal").value(130000));
        clock.set(LocalDateTime.of(2026, 12, 11, 0, 0));
        mvc.perform(get("/api/venues/" + venue.slug)).andExpect(jsonPath("$.priceList.effectiveFrom").value("2026-12-11"));
    }

    private boolean matches(String from, String to, int price) throws Exception {
        return mvc.perform(get("/api/venues?date=" + DAY + "&from=" + from + "&to=" + to
                        + "&people=2&size=200&maxPrice=" + price))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString().contains(venue.slug);
    }

    @Test
    void searchRequiresOneAvailableRoomForEntireWindowAndIgnoresExpiredHolds() throws Exception {
        assertThat(matches("19:00", "19:30", 50000)).isFalse();
        assertThat(matches("17:00", "19:00", 40000)).isFalse();
        assertThat(matches("19:00", "21:00", 50000)).isTrue();
        User buyer = user("0912345678");
        bookRooms(buyer, item(venue.room1, DAY + "T19:00:00+07:00", 60),
                item(venue.room2, DAY + "T20:00:00+07:00", 60)).andExpect(status().isCreated());
        assertThat(matches("19:00", "21:00", 50000)).isFalse();
        assertThat(matches("19:00", "20:00", 50000)).isTrue();
        assertThat(matches("20:00", "21:00", 50000)).isTrue();
        clock.set(LocalDateTime.of(2026, 12, 10, 10, 15));
        assertThat(matches("19:00", "21:00", 50000)).isTrue();
    }

    // ---------------------------------------------------------------- channels

    @Test
    void pushSubscriptionsAndTelegramLinkCodes() throws Exception {
        User u = user(null);
        mvc.perform(get("/api/push/public-key")).andExpect(status().isOk());
        String sub = """
                {"endpoint": "https://push.example.com/send/abc", "keys": {"p256dh": "BPx-1_y", "auth": "a_b-c"}}""";
        // keys are not configured in tests
        expectCode(mvc.perform(as(u, json(post("/api/me/push-subscriptions"), sub))), 409, "PUSH_NOT_CONFIGURED");
        mvc.perform(as(u, json(post("/api/me/push-subscriptions"), """
                {"endpoint": "http://insecure.example.com", "keys": {"p256dh": "x", "auth": "y"}}""")))
                .andExpect(status().isBadRequest());
        mvc.perform(as(u, delete("/api/me/push-subscriptions").param("endpoint", "https://push.example.com/send/abc")))
                .andExpect(status().isNoContent());

        mvc.perform(as(u, get("/api/me/telegram")))
                .andExpect(jsonPath("$.configured").value(false)).andExpect(jsonPath("$.linked").value(false));
        expectCode(mvc.perform(as(u, post("/api/me/telegram/link"))), 409, "TELEGRAM_NOT_CONFIGURED");
        jdbc.sql("UPDATE users SET telegram_chat_id = 987654321 WHERE id = ?").param(u.id).update();
        mvc.perform(as(u, get("/api/me/telegram"))).andExpect(jsonPath("$.linked").value(true));
        mvc.perform(as(u, delete("/api/me/telegram"))).andExpect(status().isNoContent());
        assertThat(jdbc.sql("SELECT telegram_chat_id IS NULL FROM users WHERE id = ?").param(u.id)
                .query(Boolean.class).single()).isTrue();
    }

    // ---------------------------------------------------------------- helpers

    private record User(long id, String email, String token) {
    }

    private record TestVenue(long id, String slug, long room1, long room2) {
    }

    private User user(String phone) throws Exception {
        String email = "khach-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String body = mvc.perform(json(post("/api/auth/register"), """
                {"email": "%s", "password": "matkhau123", "displayName": "Người Thử"}""".formatted(email)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.user.id")).longValue();
        users.add(id);
        if (phone != null) {
            jdbc.sql("UPDATE users SET phone = ? WHERE id = ?").params(phone, id).update();
        }
        return new User(id, email, JsonPath.read(body, "$.accessToken"));
    }

    /**
     * Open 09:00 - 02:00 daily, minimum 60 minutes; Couple box rooms "Phòng 1" and "Phòng 2";
     * 40,000 VND/hour until 18:00, 50,000 from 18:00 to 02:00.
     */
    private TestVenue venue(Long ownerId) {
        String slug = "dat-" + UUID.randomUUID().toString().substring(0, 8);
        long id = jdbc.sql("""
                INSERT INTO venues (name, slug, address_raw, ward, location, owner_id, min_booking_minutes)
                VALUES (?, ?, '1 Phố Thử, Hà Nội', 'Cầu Giấy', ST_SetSRID(ST_MakePoint(105.78, 21.02), 4326)::geography, ?, 60)
                RETURNING id""").params("Quán " + slug, slug, ownerId).query(Long.class).single();
        venues.add(id);
        for (int d = 1; d <= 7; d++) {
            jdbc.sql("INSERT INTO opening_hours (venue_id, weekday, open_time, close_time) VALUES (?, ?, '09:00', '02:00')")
                    .params(id, d).update();
        }
        long type = jdbc.sql("INSERT INTO room_types (venue_id, name, min_capacity, max_capacity) VALUES (?, 'Couple box', 2, 4) RETURNING id")
                .param(id).query(Long.class).single();
        long room1 = jdbc.sql("INSERT INTO rooms (venue_id, room_type_id, name) VALUES (?, ?, 'Phòng 1') RETURNING id")
                .params(id, type).query(Long.class).single();
        long room2 = jdbc.sql("INSERT INTO rooms (venue_id, room_type_id, name) VALUES (?, ?, 'Phòng 2') RETURNING id")
                .params(id, type).query(Long.class).single();
        long list = jdbc.sql("""
                INSERT INTO price_lists (venue_id, origin, effective_from, confirmed_at)
                VALUES (?, 'ADMIN', '2026-10-01', '2026-10-01') RETURNING id""").param(id).query(Long.class).single();
        jdbc.sql("""
                INSERT INTO price_rules (price_list_id, room_type_id, day_group, start_time, end_time, price_per_hour)
                VALUES (?, ?, '{1,2,3,4,5,6,7}', '09:00', '18:00', 40000), (?, ?, '{1,2,3,4,5,6,7}', '18:00', '02:00', 50000)""")
                .params(list, type, list, type).update();
        return new TestVenue(id, slug, room1, room2);
    }

    private ResultActions book(User user, long roomId, String start, int minutes) throws Exception {
        return bookRooms(user, item(roomId, start, minutes));
    }

    /** One request for several rooms, items from {@link #item}. */
    private ResultActions bookRooms(User user, String... items) throws Exception {
        return mvc.perform(as(user, json(post("/api/bookings"), "{\"items\": [" + String.join(", ", items) + "]}")));
    }

    private static String item(long roomId, String start, int minutes) {
        return """
                {"roomId": %d, "start": "%s", "minutes": %d}""".formatted(roomId, start, minutes);
    }

    /** Id of the first booking of a request. */
    private static long bookedId(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$[0].id")).longValue();
    }

    private String ownerPath(String rest) {
        return "/api/owner/venues/" + venue.id + "/" + rest;
    }

    private static void expectCode(ResultActions result, int status, String code) throws Exception {
        MvcResult r = result.andReturn();
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(status);
        assertThat((String) JsonPath.read(r.getResponse().getContentAsString(), "$.code")).isEqualTo(code);
    }

    @SafeVarargs
    private static List<Integer> parallel(Callable<Integer>... calls) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(calls.length)) {
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> c : calls) {
                futures.add(pool.submit(c));
            }
            List<Integer> out = new ArrayList<>();
            for (Future<Integer> f : futures) {
                out.add(f.get());
            }
            return out;
        }
    }

    private long count(long userId, String type) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE user_id = ? AND type = ?").params(userId, type)
                .query(Long.class).single();
    }

    private Map<String, Object> lastNotification(long userId) {
        return jdbc.sql("SELECT id, type, content, link FROM notifications WHERE user_id = ? ORDER BY id DESC LIMIT 1")
                .param(userId).query().singleRow();
    }

    private static long id(String body) {
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private static <B extends AbstractMockHttpServletRequestBuilder<B>> B as(User user, B req) {
        return req.header(HttpHeaders.AUTHORIZATION, "Bearer " + user.token);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, String body) {
        return req.contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
