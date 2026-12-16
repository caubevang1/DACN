package vn.musicbox.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.testcontainers.postgresql.PostgreSQLContainer;

import vn.musicbox.MutableClock;
import vn.musicbox.job.Job;
import vn.musicbox.job.JobFailedException;
import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobRunner;
import vn.musicbox.job.JobTypes;
import vn.musicbox.llm.LlmResults.EventItem;
import vn.musicbox.llm.LlmResults.HoursItem;
import vn.musicbox.llm.LlmResults.OpeningHoursResult;
import vn.musicbox.llm.LlmResults.PostResult;
import vn.musicbox.llm.LlmResults.PriceListResult;
import vn.musicbox.llm.LlmResults.RoomTypeItem;
import vn.musicbox.llm.LlmResults.RuleItem;
import vn.musicbox.notification.channel.EmailChannel;
import vn.musicbox.notification.worker.SendNotificationHandler;

/** Owner posts, follow-up reminders and email delivery, running as musicbox_worker. */
@WorkerIntegrationTest
class OwnerWorkerTests {

    @Autowired
    JobQueue queue;

    @Autowired
    JobRunner runner;

    @Autowired
    JdbcClient jdbc;     // role musicbox_worker

    @Autowired
    FakeLlmGateway llm;

    @Autowired
    MutableClock clock;

    @Autowired
    PostgreSQLContainer postgres;

    private JdbcClient owner;
    private long ownerId;
    private long venue;

    @BeforeEach
    void setUp() {
        owner = WorkerSupport.owner(postgres);
        owner.sql("DELETE FROM jobs").update();
        llm.reset();
        clock.set(LocalDateTime.of(2026, 12, 10, 10, 0));
        ownerId = owner.sql("SELECT id FROM users WHERE email = 'chuquan@example.com'").query(Long.class).single();
        String slug = "chu-" + UUID.randomUUID().toString().substring(0, 8);
        venue = owner.sql("""
                INSERT INTO venues (name, slug, address_raw, owner_id) VALUES ('Quán Chủ Thử', ?, '1 Phố Thử', ?)
                RETURNING id""").params(slug, ownerId).query(Long.class).single();
        long type = owner.sql("INSERT INTO room_types (venue_id, name, min_capacity, max_capacity) VALUES (?, 'Phòng nhỏ', 1, 4) RETURNING id")
                .param(venue).query(Long.class).single();
        long list = owner.sql("""
                INSERT INTO price_lists (venue_id, origin, effective_from, confirmed_at)
                VALUES (?, 'OWNER', '2026-12-01', '2026-12-01') RETURNING id""").param(venue).query(Long.class).single();
        owner.sql("""
                INSERT INTO price_rules (price_list_id, room_type_id, day_group, start_time, end_time, price_per_hour)
                VALUES (?, ?, '{1,2,3,4,5,6,7}', '09:00', '23:00', 40000)""").params(list, type).update();
    }

    @AfterEach
    void cleanUp() {
        clock.reset();
        owner.sql("DELETE FROM notifications WHERE user_id = ?").param(ownerId).update();
        owner.sql("DELETE FROM proposals WHERE venue_id = ?").param(venue).update();
        owner.sql("DELETE FROM price_lists WHERE venue_id = ?").param(venue).update();
        owner.sql("DELETE FROM sources WHERE venue_id = ?").param(venue).update();
        owner.sql("DELETE FROM venues WHERE id = ?").param(venue).update();
        owner.sql("DELETE FROM jobs").update();
    }

    @Test
    void ownerPostWithChangesAwaitsTheOwnerAndNotifiesThem() {
        long source = ownerSource("Bảng giá mới từ 1/1 và khuyến mãi khai trương");
        llm.post = (text, v) -> new PostResult("PRICE_CHANGE", 0.9, price(50000),
                List.of(new EventItem("PROMOTION", "Giảm 20% tuần đầu", null, "2026-12-10", "2026-12-17")), null, null);
        run(JobTypes.READ_POST, "sourceId", source);

        assertThat(jdbc.sql("SELECT target_type || ':' || status FROM proposals WHERE source_id = ? ORDER BY target_type")
                .param(source).query(String.class).list())
                .containsExactly("EVENT:AWAITING_OWNER", "PRICE_LIST:AWAITING_OWNER");
        assertThat(result(source)).isEqualTo("CHANGED");
        Map<String, Object> n = notification();
        assertThat(n.get("type")).isEqualTo("CHANGES_TO_CONFIRM");
        assertThat((String) n.get("content")).contains("có thay đổi về bảng giá và 1 sự kiện mới");
        assertThat(n.get("link")).isEqualTo("/owner/venues/" + venue + "/confirm");
        assertThat(jdbc.sql("SELECT count(*) FROM jobs WHERE type = 'send_notification' AND payload ->> 'notificationId' = ?")
                .param(String.valueOf(n.get("id"))).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void ownerPostWithNothingNewTellsTheOwnerWithoutProposals() {
        long source = ownerSource("Bảng giá như cũ");
        llm.post = (text, v) -> new PostResult("PRICE_CHANGE", 0.9, price(40000), List.of(), null, null);
        run(JobTypes.READ_POST, "sourceId", source);
        assertThat(result(source)).isEqualTo("NO_NEW_INFO");
        assertThat(jdbc.sql("SELECT count(*) FROM proposals WHERE source_id = ?").param(source).query(Long.class).single())
                .isZero();
        assertThat((String) notification().get("content")).contains("không có thông tin mới");

        // same post sent again after a change was proposed: the existing proposal is not duplicated
        long first = ownerSource("Giá mới");
        long again = ownerSource("Giá mới");
        llm.post = (text, v) -> new PostResult("PRICE_CHANGE", 0.9, price(55000), List.of(), null, null);
        run(JobTypes.READ_POST, "sourceId", first);
        run(JobTypes.READ_POST, "sourceId", again);
        assertThat(result(again)).isEqualTo("NO_NEW_INFO");
    }

    @Test
    void aNewWeeklyScheduleBecomesAnOpeningHoursProposalUnlessItIsTheSameOrInvalid() {
        owner.sql("INSERT INTO opening_hours (venue_id, weekday, open_time, close_time) VALUES (?, 1, '09:00', '23:00')")
                .param(venue).update();
        long same = ownerSource("Giờ như cũ");
        llm.post = (text, v) -> new PostResult("HOURS", 0.9, null, List.of(),
                new OpeningHoursResult(List.of(new HoursItem(List.of(1), "09:00", "23:00")), null), null);
        run(JobTypes.READ_POST, "sourceId", same);
        assertThat(result(same)).isEqualTo("NO_NEW_INFO");

        long overlapping = ownerSource("Giờ lỗi");
        llm.post = (text, v) -> new PostResult("HOURS", 0.9, null, List.of(), new OpeningHoursResult(
                List.of(new HoursItem(List.of(1), "18:00", "04:00"), new HoursItem(List.of(2), "03:00", "10:00")), null),
                null);
        run(JobTypes.READ_POST, "sourceId", overlapping);
        assertThat(result(overlapping)).isEqualTo("IRRELEVANT");

        long changed = ownerSource("Từ 15/12 quán mở 9h - 2h sáng hằng ngày");
        llm.post = (text, v) -> new PostResult("HOURS", 0.8, null, List.of(), new OpeningHoursResult(
                List.of(new HoursItem(List.of(1, 2, 3, 4, 5, 6, 7), "09:00", "02:00")), "2026-12-15"), "Giờ mới");
        run(JobTypes.READ_POST, "sourceId", changed);
        Map<String, Object> p = jdbc.sql("""
                SELECT target_type, status, jsonb_array_length(content -> 'hours') AS ranges,
                       content ->> 'effectiveFrom' AS effective
                FROM proposals WHERE source_id = ?""").param(changed).query().singleRow();
        assertThat(p).containsEntry("target_type", "OPENING_HOURS").containsEntry("status", "AWAITING_OWNER")
                .containsEntry("ranges", 7).containsEntry("effective", "2026-12-15");
        assertThat((String) notification().get("content")).contains("có thay đổi về giờ mở cửa");
    }

    @Test
    void followUpRemindsOnceAfterThreeDaysAndEscalatesAfterSeven() {
        long fresh = awaiting("2026-12-09T10:00:00+07:00");
        long remind = awaiting("2026-12-06T10:00:00+07:00");
        long escalate = awaiting("2026-12-02T10:00:00+07:00");

        run(JobTypes.OWNER_FOLLOW_UP, null, null);
        assertThat(status(fresh)).isEqualTo("AWAITING_OWNER");
        assertThat(status(remind)).isEqualTo("AWAITING_OWNER");
        assertThat(status(escalate)).isEqualTo("PENDING");
        assertThat(jdbc.sql("SELECT reminded_at IS NOT NULL FROM proposals WHERE id = ?").param(remind)
                .query(Boolean.class).single()).isTrue();
        assertThat((String) notification().get("content")).contains("Nhắc lại").contains("còn 1 mục thay đổi");

        clock.set(LocalDateTime.of(2026, 12, 10, 11, 0));
        run(JobTypes.OWNER_FOLLOW_UP, null, null);
        assertThat(owner.sql("SELECT count(*) FROM notifications WHERE user_id = ?").param(ownerId).query(Long.class)
                .single()).isEqualTo(1);

        // the worker still cannot approve anything
        assertThatThrownBy(() -> jdbc.sql("UPDATE proposals SET reviewer_id = ? WHERE id = ?").params(ownerId, fresh)
                .update()).isInstanceOf(DataAccessException.class).hasStackTraceContaining("permission denied");
    }

    @Test
    void emailIsSkippedWithoutSmtpSentWhenConfiguredAndRetriedOnFailure() {
        long id = owner.sql("""
                INSERT INTO notifications (user_id, type, content, link) VALUES (?, 'CHANGES_TO_CONFIRM', 'Có 2 thay đổi', '/owner')
                RETURNING id""").param(ownerId).query(Long.class).single();
        run(JobTypes.SEND_NOTIFICATION, "notificationId", id);   // SMTP_HOST is empty in tests
        assertThat(emailStatus(id)).isEqualTo("SKIPPED");

        List<SimpleMailMessage> sent = new ArrayList<>();
        SendNotificationHandler handler = handler(new JavaMailSenderImpl() {
            @Override
            public void send(SimpleMailMessage... messages) {
                sent.addAll(List.of(messages));
            }
        });
        Job job = new Job(1, JobTypes.SEND_NOTIFICATION, tools.jackson.databind.json.JsonMapper.builder().build()
                .valueToTree(Map.of("notificationId", id)), 1, java.util.UUID.randomUUID());
        resetChannels(id);
        handler.handle(job);
        assertThat(emailStatus(id)).isEqualTo("SENT");
        assertThat(sent).singleElement().satisfies(m -> {
            assertThat(m.getTo()).containsExactly("chuquan@example.com");
            assertThat(m.getSubject()).contains("chờ bạn xác nhận");
            assertThat(m.getText()).contains("Có 2 thay đổi").contains("https://musicbox.test/owner");
        });
        handler.handle(job);                              // a retry does not send it again
        assertThat(sent).hasSize(1);

        SendNotificationHandler failing = handler(new JavaMailSenderImpl() {
            @Override
            public void send(SimpleMailMessage... messages) {
                throw new MailSendException("connection refused");
            }
        });
        resetChannels(id);
        assertThatThrownBy(() -> failing.handle(job))
                .isInstanceOfSatisfying(JobFailedException.class, e -> assertThat(e.retryable()).isTrue());
        assertThat(emailStatus(id)).isEqualTo("FAILED");
    }

    // ---------------------------------------------------------------- helpers

    private SendNotificationHandler handler(JavaMailSender sender) {
        var provider = new StaticListableBeanFactory(Map.of("mailSender", sender)).getBeanProvider(JavaMailSender.class);
        EmailChannel email = new EmailChannel(provider, "localhost", "no-reply@musicbox.test", "https://musicbox.test/");
        return new SendNotificationHandler(jdbc, List.of(email), tools.jackson.databind.json.JsonMapper.builder().build());
    }

    private void resetChannels(long notificationId) {
        owner.sql("UPDATE notifications SET channel_status = '{}' WHERE id = ?").param(notificationId).update();
    }

    private static PriceListResult price(int smallRoom) {
        return new PriceListResult(true, 0.9, null, List.of(new RoomTypeItem("Phòng nhỏ", 1, 4)),
                List.of(new RuleItem("Phòng nhỏ", List.of(1, 2, 3, 4, 5, 6, 7), "09:00", "23:00", smallRoom, false)),
                null);
    }

    private long ownerSource(String text) {
        return owner.sql("""
                INSERT INTO sources (venue_id, kind, channel, content_text, collected_at)
                VALUES (?, 'OWNER', 'OWNER_SUBMIT', ?, '2026-12-10T09:00:00+07:00') RETURNING id""")
                .params(venue, text).query(Long.class).single();
    }

    private long awaiting(String createdAt) {
        return owner.sql("""
                INSERT INTO proposals (venue_id, target_type, content, confidence, model, prompt_version, input_hash,
                                       base_version, status, created_at)
                VALUES (?, 'EVENT', '{}', 0.9, 'fake-model', 'test-v1', ?, 1, 'AWAITING_OWNER', CAST(? AS timestamptz))
                RETURNING id""")
                .params(venue, UUID.randomUUID().toString(), createdAt).query(Long.class).single();
    }

    private void run(String type, String key, Object value) {
        queue.enqueue(type, key == null ? Map.of() : Map.of(key, value), null).orElseThrow();
        runner.runPending();
    }

    private Map<String, Object> notification() {
        return jdbc.sql("SELECT id, type, content, link FROM notifications WHERE user_id = ? ORDER BY id DESC LIMIT 1")
                .param(ownerId).query().singleRow();
    }

    private String result(long sourceId) {
        return jdbc.sql("SELECT result FROM sources WHERE id = ?").param(sourceId).query(String.class).single();
    }

    private String status(long proposalId) {
        return jdbc.sql("SELECT status FROM proposals WHERE id = ?").param(proposalId).query(String.class).single();
    }

    private String emailStatus(long notificationId) {
        return jdbc.sql("SELECT channel_status ->> 'email' FROM notifications WHERE id = ?").param(notificationId)
                .query(String.class).single();
    }
}
