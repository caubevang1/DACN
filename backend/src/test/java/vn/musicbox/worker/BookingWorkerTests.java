package vn.musicbox.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.json.JsonMapper;
import vn.musicbox.MutableClock;
import vn.musicbox.job.JobFailedException;
import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobRunner;
import vn.musicbox.job.JobTypes;
import vn.musicbox.notification.channel.NotificationChannel;
import vn.musicbox.notification.channel.PushChannel;
import vn.musicbox.notification.channel.PushGateway;
import vn.musicbox.notification.telegram.TelegramLinker;
import vn.musicbox.notification.worker.SendNotificationHandler;

/** Booking tick, notification channels and Telegram linking, running as musicbox_worker. */
@WorkerIntegrationTest
class BookingWorkerTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    JobQueue queue;

    @Autowired
    JobRunner runner;

    @Autowired
    JdbcClient jdbc;     // role musicbox_worker

    @Autowired
    MutableClock clock;

    @Autowired
    TelegramLinker linker;

    @Autowired
    PostgreSQLContainer postgres;

    private JdbcClient owner;
    private long ownerId;
    private long customerId;
    private long venue;
    private long room;

    @BeforeEach
    void setUp() {
        owner = WorkerSupport.owner(postgres);
        owner.sql("DELETE FROM jobs").update();
        clock.set(LocalDateTime.of(2026, 12, 10, 10, 0));
        ownerId = owner.sql("SELECT id FROM users WHERE email = 'chuquan@example.com'").query(Long.class).single();
        customerId = owner.sql("SELECT id FROM users WHERE email = 'khach@example.com'").query(Long.class).single();
        String slug = "dat-" + UUID.randomUUID().toString().substring(0, 8);
        venue = owner.sql("""
                INSERT INTO venues (name, slug, address_raw, owner_id) VALUES ('Quán Đặt Thử', ?, '1 Phố Thử', ?)
                RETURNING id""").params(slug, ownerId).query(Long.class).single();
        owner.sql("INSERT INTO opening_hours (venue_id, weekday, open_time, close_time) VALUES (?, 4, '09:00', '02:00')")
                .param(venue).update();
        long type = owner.sql("INSERT INTO room_types (venue_id, name, min_capacity, max_capacity) VALUES (?, 'Couple box', 2, 4) RETURNING id")
                .param(venue).query(Long.class).single();
        room = owner.sql("INSERT INTO rooms (venue_id, room_type_id, name) VALUES (?, ?, 'Phòng 1') RETURNING id")
                .params(venue, type).query(Long.class).single();
    }

    @AfterEach
    void cleanUp() {
        clock.reset();
        owner.sql("DELETE FROM bookings WHERE room_id IN (SELECT id FROM rooms WHERE venue_id = ?)").param(venue).update();
        owner.sql("DELETE FROM notifications WHERE user_id IN (?, ?)").params(ownerId, customerId).update();
        owner.sql("DELETE FROM push_subscriptions WHERE user_id = ?").param(customerId).update();
        owner.sql("""
                UPDATE users SET telegram_chat_id = NULL, telegram_link_code = NULL, telegram_link_expires_at = NULL
                WHERE id IN (?, ?)""").params(ownerId, customerId).update();
        owner.sql("DELETE FROM venues WHERE id = ?").param(venue).update();
        owner.sql("DELETE FROM jobs").update();
    }

    // ---------------------------------------------------------------- booking tick

    @Test
    void tickRemindsOnceExpiresAndCompletes() {
        long pending = booking("PENDING", "2026-12-10T19:00:00+07:00", "2026-12-10T21:00:00+07:00",
                "2026-12-10T10:00:00+07:00");
        long finished = booking("CONFIRMED", "2026-12-10T08:00:00+07:00", "2026-12-10T09:00:00+07:00", null);

        clock.set(LocalDateTime.of(2026, 12, 10, 10, 9));
        tick();
        assertThat(count(ownerId, "BOOKING_REMINDER")).isZero();
        assertThat(status(finished)).isEqualTo("COMPLETED");
        assertThat(count(customerId, "BOOKING_COMPLETED")).isEqualTo(1);       // a thank-you in the app only
        assertThat(lastContent(customerId)).contains("Cảm ơn bạn đã hát").contains("đã hoàn thành");
        assertThat(jdbc.sql("SELECT channel_status::text FROM notifications WHERE user_id = ? AND type = 'BOOKING_COMPLETED'")
                .param(customerId).query(String.class).single()).isEqualTo("{}");

        clock.set(LocalDateTime.of(2026, 12, 10, 10, 10));
        tick();
        tick();
        assertThat(count(ownerId, "BOOKING_REMINDER")).isEqualTo(1);
        assertThat(lastContent(ownerId)).contains("Nhắc").contains("còn khoảng 5 phút");
        assertThat(status(pending)).isEqualTo("PENDING");

        clock.set(LocalDateTime.of(2026, 12, 10, 10, 15));
        tick();
        assertThat(status(pending)).isEqualTo("CANCELLED:EXPIRED");
        assertThat(lastContent(customerId)).contains("đã tự hủy");
        assertThat(lastContent(ownerId)).contains("đã tự hủy");
        // notifications were delivered on every channel (all off in tests)
        assertThat(jdbc.sql("SELECT channel_status::text FROM notifications WHERE user_id = ? ORDER BY id DESC LIMIT 1")
                .param(customerId).query(String.class).single())
                .contains("\"email\": \"SKIPPED\"").contains("\"push\": \"SKIPPED\"").contains("\"telegram\": \"SKIPPED\"");

        // the worker still cannot touch anything but status and reason
        assertThatThrownBy(() -> jdbc.sql("UPDATE bookings SET price_total = 0 WHERE id = ?").param(pending).update())
                .isInstanceOf(DataAccessException.class).hasStackTraceContaining("permission denied");
    }

    @Test
    void roomsBookedTogetherAreRemindedAndExpiredOnce() {
        long type = owner.sql("SELECT room_type_id FROM rooms WHERE id = ?").param(room).query(Long.class).single();
        long room2 = owner.sql("INSERT INTO rooms (venue_id, room_type_id, name) VALUES (?, ?, 'Phòng 2') RETURNING id")
                .params(venue, type).query(Long.class).single();
        UUID request = UUID.randomUUID();
        long a = booking(room, request, "2026-12-10T19:00:00+07:00", "2026-12-10T21:00:00+07:00");
        long b = booking(room2, request, "2026-12-10T20:00:00+07:00", "2026-12-10T22:00:00+07:00");

        clock.set(LocalDateTime.of(2026, 12, 10, 10, 10));
        tick();
        tick();
        assertThat(count(ownerId, "BOOKING_REMINDER")).isEqualTo(1);
        assertThat(lastContent(ownerId)).contains("Phòng 1 (Couple box) 19:00–21:00, Phòng 2 (Couple box) 20:00–22:00");

        clock.set(LocalDateTime.of(2026, 12, 10, 10, 15));
        tick();
        assertThat(status(a)).isEqualTo("CANCELLED:EXPIRED");
        assertThat(status(b)).isEqualTo("CANCELLED:EXPIRED");
        assertThat(count(customerId, "BOOKING_CANCELLED")).isEqualTo(1);
        assertThat(count(ownerId, "BOOKING_CANCELLED")).isEqualTo(1);
        assertThat(lastContent(customerId)).contains("Phòng 1").contains("Phòng 2").contains("đã tự hủy");
    }

    @Test
    void tickReusesOneJobRow() {
        queue.rearm(JobTypes.BOOKING_TICK);
        queue.rearm(JobTypes.BOOKING_TICK);
        runner.runPending();
        queue.rearm(JobTypes.BOOKING_TICK);
        assertThat(jdbc.sql("SELECT status FROM jobs WHERE type = 'booking_tick'").query(String.class).list())
                .containsExactly("PENDING");
    }

    // ---------------------------------------------------------------- channels

    @Test
    void eachChannelIsRecordedAndARetryOnlyRepeatsTheFailedOne() {
        long id = notification(customerId);
        AtomicInteger aCalls = new AtomicInteger();
        AtomicInteger cCalls = new AtomicInteger();
        boolean[] cFails = { true };
        List<NotificationChannel> channels = List.of(
                channel("a", d -> {
                    aCalls.incrementAndGet();
                    return NotificationChannel.SENT;
                }),
                channel("b", d -> NotificationChannel.SKIPPED),
                channel("c", d -> {
                    cCalls.incrementAndGet();
                    if (cFails[0]) {
                        throw new NotificationChannel.ChannelFailure("down", null);
                    }
                    return NotificationChannel.SENT;
                }));
        SendNotificationHandler handler = new SendNotificationHandler(jdbc, channels, JSON);

        assertThatThrownBy(() -> handler.deliver(id))
                .isInstanceOfSatisfying(JobFailedException.class, e -> assertThat(e.retryable()).isTrue());
        assertThat(channelStatus(id)).isEqualTo(Map.of("a", "SENT", "b", "SKIPPED", "c", "FAILED"));

        cFails[0] = false;
        handler.deliver(id);
        assertThat(channelStatus(id)).isEqualTo(Map.of("a", "SENT", "b", "SKIPPED", "c", "SENT"));
        assertThat(aCalls).hasValue(1);
        assertThat(cCalls).hasValue(2);
    }

    @Test
    void pushGoesToEveryBrowserAndGoneSubscriptionsAreDeleted() {
        long gone = subscription("https://push.example.com/gone");
        subscription("https://push.example.com/ok");
        List<String> sent = new ArrayList<>();
        PushGateway gateway = new PushGateway() {
            @Override
            public boolean configured() {
                return true;
            }

            @Override
            public int send(Subscription s, byte[] payload) {
                sent.add(s.endpoint() + " " + new String(payload, java.nio.charset.StandardCharsets.UTF_8));
                return s.endpoint().endsWith("gone") ? 410 : 201;
            }
        };
        PushChannel push = new PushChannel(jdbc, gateway, JSON);
        NotificationChannel.Delivery d = new NotificationChannel.Delivery(1, customerId, "NEW_BOOKING",
                "Có đơn đặt phòng mới", "Đơn mới: Phòng 1", "/booking", "khach@example.com", "Khách", null);

        assertThat(push.send(d)).isEqualTo("SENT");
        assertThat(sent).hasSize(2).allSatisfy(s -> assertThat(s).contains("\"title\":\"Có đơn đặt phòng mới\"")
                .contains("\"link\":\"/booking\""));
        assertThat(jdbc.sql("SELECT count(*) FROM push_subscriptions WHERE id = ?").param(gone).query(Long.class)
                .single()).isZero();

        PushGateway down = new PushGateway() {
            @Override
            public boolean configured() {
                return true;
            }

            @Override
            public int send(Subscription s, byte[] payload) {
                return 503;
            }
        };
        assertThatThrownBy(() -> new PushChannel(jdbc, down, JSON).send(d))
                .isInstanceOf(NotificationChannel.ChannelFailure.class);
    }

    // ---------------------------------------------------------------- Telegram

    @Test
    void telegramStartCodeLinksTheChatOnce() {
        owner.sql("UPDATE users SET telegram_link_code = 'MaHopLe123', telegram_link_expires_at = ? WHERE id = ?")
                .params(java.time.OffsetDateTime.parse("2026-12-10T10:15:00+07:00"), customerId).update();
        owner.sql("UPDATE users SET telegram_chat_id = 555 WHERE id = ?").param(ownerId).update();

        assertThat(linker.handle(555, "khach_hn", "/start MaHopLe123"))
                .hasValueSatisfying(r -> assertThat(r).contains("Đã liên kết"));
        assertThat(chat(customerId)).isEqualTo(555L);
        assertThat(owner.sql("SELECT telegram_username FROM users WHERE id = ?").param(customerId).query(String.class).single())
                .isEqualTo("khach_hn");
        assertThat(chat(ownerId)).isNull();            // a chat belongs to one account
        assertThat(linker.handle(555, null, "/start MaHopLe123"))
                .hasValueSatisfying(r -> assertThat(r).contains("không hợp lệ"));

        owner.sql("UPDATE users SET telegram_link_code = 'HetHan456', telegram_link_expires_at = ? WHERE id = ?")
                .params(java.time.OffsetDateTime.parse("2026-12-10T09:59:00+07:00"), ownerId).update();
        assertThat(linker.handle(777, null, "/start HetHan456")).hasValueSatisfying(r -> assertThat(r).contains("hết hạn"));
        assertThat(chat(ownerId)).isNull();
        assertThat(linker.handle(777, null, "xin chào")).hasValueSatisfying(r -> assertThat(r).contains("Kết nối Telegram"));
    }

    // ---------------------------------------------------------------- helpers

    private interface Send {
        String send(NotificationChannel.Delivery d);
    }

    private static NotificationChannel channel(String name, Send send) {
        return new NotificationChannel() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String send(Delivery delivery) {
                return send.send(delivery);
            }
        };
    }

    private long booking(String status, String start, String end, String createdAt) {
        boolean pending = "PENDING".equals(status);
        return owner.sql("""
                INSERT INTO bookings (room_id, user_id, kind, period, status, expires_at, price_total, contact_phone,
                                      created_at)
                VALUES (?, ?, 'ONLINE', tstzrange(CAST(? AS timestamptz), CAST(? AS timestamptz), '[)'), ?,
                        CAST(? AS timestamptz) + interval '15 minutes', 100000, '0912345678',
                        coalesce(CAST(? AS timestamptz), now()))
                RETURNING id""")
                .params(room, customerId, start, end, status, pending ? createdAt : null, createdAt)
                .query(Long.class).single();
    }

    /** A pending booking of a request, made at 10:00. */
    private long booking(long roomId, UUID request, String start, String end) {
        return owner.sql("""
                INSERT INTO bookings (room_id, user_id, kind, period, status, expires_at, price_total, contact_phone,
                                      created_at, request_id)
                VALUES (?, ?, 'ONLINE', tstzrange(CAST(? AS timestamptz), CAST(? AS timestamptz), '[)'), 'PENDING',
                        CAST('2026-12-10T10:15:00+07:00' AS timestamptz), 100000, '0912345678',
                        CAST('2026-12-10T10:00:00+07:00' AS timestamptz), ?)
                RETURNING id""")
                .params(roomId, customerId, start, end, request)
                .query(Long.class).single();
    }

    private void tick() {
        queue.rearm(JobTypes.BOOKING_TICK);
        runner.runPending();
    }

    private String status(long id) {
        return jdbc.sql("SELECT status || coalesce(':' || cancel_reason, '') FROM bookings WHERE id = ?").param(id)
                .query(String.class).single();
    }

    private long count(long userId, String type) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE user_id = ? AND type = ?").params(userId, type)
                .query(Long.class).single();
    }

    private String lastContent(long userId) {
        return jdbc.sql("SELECT content FROM notifications WHERE user_id = ? ORDER BY id DESC LIMIT 1").param(userId)
                .query(String.class).single();
    }

    private long notification(long userId) {
        return owner.sql("INSERT INTO notifications (user_id, type, content) VALUES (?, 'OTHER', 'Thử') RETURNING id")
                .param(userId).query(Long.class).single();
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> channelStatus(long id) {
        return JSON.readValue(jdbc.sql("SELECT channel_status::text FROM notifications WHERE id = ?").param(id)
                .query(String.class).single(), Map.class);
    }

    private long subscription(String endpoint) {
        return owner.sql("INSERT INTO push_subscriptions (user_id, endpoint, p256dh, auth) VALUES (?, ?, 'k', 'a') RETURNING id")
                .params(customerId, endpoint).query(Long.class).single();
    }

    private Long chat(long userId) {
        return jdbc.sql("SELECT telegram_chat_id FROM users WHERE id = ?").param(userId).query(Long.class)
                .optional().orElse(null);
    }
}
