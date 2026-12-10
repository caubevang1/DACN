package vn.musicbox.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;

import vn.musicbox.InMemoryFileStorage;
import vn.musicbox.MutableClock;
import vn.musicbox.ingestion.geo.Geocoder.GeoPoint;
import vn.musicbox.job.JobQueue;
import vn.musicbox.job.JobRunner;
import vn.musicbox.job.JobTypes;
import vn.musicbox.llm.LlmResults.AddressResult;
import vn.musicbox.llm.LlmResults.DuplicateVerdict;
import vn.musicbox.llm.LlmResults.EventItem;
import vn.musicbox.llm.LlmResults.PostResult;
import vn.musicbox.llm.LlmResults.PriceListResult;
import vn.musicbox.llm.LlmResults.RoomTypeItem;
import vn.musicbox.llm.LlmResults.RuleItem;
import vn.musicbox.llm.Prompts;
import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.pricing.repository.PriceReadRepository;

/** Worker handlers with a fake model, running as the real musicbox_worker role. */
@WorkerIntegrationTest
class PipelineWorkerTests {

    private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 1, 2, 3 };

    @Autowired
    JobQueue queue;

    @Autowired
    JobRunner runner;

    @Autowired
    JdbcClient jdbc;     // role musicbox_worker

    @Autowired
    PriceReadRepository prices;

    @Autowired
    FakeLlmGateway llm;

    @Autowired
    FakeGeocoder geocoder;

    @Autowired
    InMemoryFileStorage storage;

    @Autowired
    MutableClock clock;

    @Autowired
    PostgreSQLContainer postgres;

    private JdbcClient owner;
    private long lici;

    @BeforeEach
    void setUp() {
        owner = WorkerSupport.owner(postgres);
        owner.sql("DELETE FROM jobs").update();
        llm.reset();
        geocoder.queries.clear();
        geocoder.answer = q -> Optional.empty();
        clock.set(LocalDateTime.of(2026, 12, 10, 10, 0));
        lici = owner.sql("SELECT id FROM venues WHERE slug = 'lici-music-box'").query(Long.class).single();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    // ---------------------------------------------------------------- price images

    @Test
    void priceImageBecomesOneProposalWithRuleWarnings() {
        long source = imageSource(lici, PNG);
        llm.priceList = venue -> {
            assertThat(venue.roomTypes()).contains("S-Box (1–2 người)");
            return new PriceListResult(true, 0.9, "2026-12-15",
                    List.of(new RoomTypeItem("s-box", null, null), new RoomTypeItem("Phòng VIP", 8, 12)),
                    List.of(new RuleItem("S-Box", List.of(1, 2, 3, 4, 5), "09:00", "18:00", 30, null),
                            new RuleItem("S-Box", List.of(5), "17:00", "23:00", 45000, false),
                            new RuleItem("Phòng VIP", List.of(6, 7), "10:00", "02:00", 150000, false)),
                    "Ngày lễ +20%");
        };
        run(JobTypes.EXTRACT_PRICE, source);

        Map<String, Object> p = proposalOf(source);
        assertThat(p.get("target_type")).isEqualTo("PRICE_LIST");
        assertThat(p.get("status")).isEqualTo("PENDING");
        assertThat(p.get("model")).isEqualTo("fake-model");
        assertThat(p.get("prompt_version")).isEqualTo("extract-price-v1");
        assertThat(((Number) p.get("base_version")).intValue()).isEqualTo(dataVersion(lici));
        assertThat(((Number) p.get("target_id")).longValue()).isEqualTo(prices.activePrice(lici).orElseThrow().id());
        // 0.9 x 0.6 (rule problems) x 0.9 (guessed unit)
        assertThat(((Number) p.get("confidence")).doubleValue()).isCloseTo(0.49, org.assertj.core.data.Offset.offset(0.001));
        String content = (String) p.get("content");
        assertThat(JsonPath.<String>read(content, "$.roomTypes[0].name")).isEqualTo("S-Box");   // existing room type name
        assertThat(JsonPath.<List<Integer>>read(content, "$.rules[?(@.start == '09:00')].pricePerHour"))
                .containsExactly(30000);
        assertThat(JsonPath.<List<Boolean>>read(content, "$.rules[?(@.start == '09:00')].unitGuessed"))
                .containsExactly(true);
        assertThat(JsonPath.<String>read(content, "$.effectiveFrom")).isEqualTo("2026-12-15");
        assertThat(JsonPath.<List<String>>read(content, "$.warnings")).singleElement().asString().contains("chồng");
        assertThat(sourceResult(source)).isEqualTo("CHANGED");

        // rerunning the same image creates no duplicate
        run(JobTypes.EXTRACT_PRICE, source);
        assertThat(count("SELECT count(*) FROM proposals WHERE source_id = ?", source)).isEqualTo(1);
    }

    @Test
    void sameTableAsCurrentIsNoNewInfo() {
        PriceDraft current = prices.activePrice(lici).orElseThrow().draft();
        long source = imageSource(lici, new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 9, 9 });
        llm.priceList = venue -> new PriceListResult(true, 0.95, null,
                current.roomTypes().stream().map(t -> new RoomTypeItem(t.name(), t.minCapacity(), t.maxCapacity())).toList(),
                current.rules().stream().map(r -> new RuleItem(r.roomType().toUpperCase(), r.days(), r.start(), r.end(),
                        r.pricePerHour(), false)).toList(),
                null);
        run(JobTypes.EXTRACT_PRICE, source);
        assertThat(sourceResult(source)).isEqualTo("NO_NEW_INFO");
        assertThat(count("SELECT count(*) FROM proposals WHERE source_id = ?", source)).isZero();
    }

    @Test
    void notAPriceListIsIrrelevant() {
        long source = imageSource(lici, new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 7 });
        llm.priceList = venue -> new PriceListResult(false, 0.9, null, List.of(), List.of(), null);
        run(JobTypes.EXTRACT_PRICE, source);
        assertThat(sourceResult(source)).isEqualTo("IRRELEVANT");
    }

    @Test
    void missingImageFailsWithoutRetry() {
        long source = jdbc.sql("""
                INSERT INTO sources (venue_id, kind, channel, file_key) VALUES (?, 'IMAGE', 'ADMIN_UPLOAD', 'khong/co.png')
                RETURNING id""").param(lici).query(Long.class).single();
        long job = run(JobTypes.EXTRACT_PRICE, source);
        assertThat(owner.sql("SELECT status || ' ' || last_error FROM jobs WHERE id = ?").param(job)
                .query(String.class).single()).startsWith("FAILED Không tìm thấy ảnh");
        assertThat(llm.calls).isEmpty();
    }

    // ---------------------------------------------------------------- posts

    @Test
    void postEventWithoutDatesUsesPostDateAndGuessesEnd() {
        long source = postSource(lici, "Tuần lễ tri ân: giảm 20% mọi phòng khung sáng!", "2026-12-05T20:00:00+07:00");
        llm.post = (text, venue) -> {
            assertThat(venue.postedAt()).isEqualTo(LocalDate.of(2026, 12, 5));
            return new PostResult("EVENT", 0.8, null,
                    List.of(new EventItem("promotion", "Giảm 20% khung sáng", "9h - 12h", null, null),
                            new EventItem("OTHER", "Sự kiện đã qua", null, "2026-11-01", "2026-11-03")), null,
                    "Bài khuyến mãi");
        };
        run(JobTypes.READ_POST, source);

        Map<String, Object> p = proposalOf(source);
        assertThat(p.get("target_type")).isEqualTo("EVENT");
        assertThat(p.get("prompt_version")).isEqualTo(Prompts.READ_POST);
        String content = (String) p.get("content");
        assertThat(JsonPath.<String>read(content, "$.type")).isEqualTo("PROMOTION");
        assertThat(JsonPath.<String>read(content, "$.startDate")).isEqualTo("2026-12-05");
        assertThat(JsonPath.<String>read(content, "$.endDate")).isEqualTo("2027-01-04");
        assertThat(JsonPath.<Boolean>read(content, "$.endGuessed")).isTrue();
        assertThat(count("SELECT count(*) FROM proposals WHERE source_id = ?", source)).isEqualTo(1);  // past event dropped
        assertThat(sourceResult(source)).isEqualTo("CHANGED");

        // another post repeating the event: already pending, nothing new
        long again = postSource(lici, "Nhắc lại: giảm 20% khung sáng", "2026-12-06T09:00:00+07:00");
        llm.post = (text, venue) -> new PostResult("EVENT", 0.8, null,
                List.of(new EventItem("PROMOTION", "Giảm 20% khung sáng", null, "2026-12-05", null)), null, null);
        run(JobTypes.READ_POST, again);
        assertThat(count("SELECT count(*) FROM proposals WHERE source_id = ?", again)).isZero();
        assertThat(sourceResult(again)).isEqualTo("NO_NEW_INFO");
    }

    @Test
    void irrelevantPostCreatesNothing() {
        long source = postSource(lici, "Quán tuyển nhân viên part-time", "2026-12-05T20:00:00+07:00");
        llm.post = (text, venue) -> new PostResult("IRRELEVANT", 0.9, null, List.of(), null, "Tin tuyển dụng");
        run(JobTypes.READ_POST, source);
        assertThat(sourceResult(source)).isEqualTo("IRRELEVANT");
        assertThat(count("SELECT count(*) FROM proposals WHERE source_id = ?", source)).isZero();
    }

    @Test
    void postWithPriceTableBecomesPriceProposal() {
        long source = postSource(lici, "Bảng giá mới từ 1/1: S-Box 40K/giờ cả tuần", "2026-12-08T09:00:00+07:00");
        llm.post = (text, venue) -> new PostResult("PRICE_CHANGE", 0.85,
                new PriceListResult(true, 0.85, "2027-01-01", List.of(),
                        List.of(new RuleItem("S-Box", List.of(1, 2, 3, 4, 5, 6, 7), "09:00", "00:00", 40000, false)), null),
                List.of(), null, "Đổi giá");
        run(JobTypes.READ_POST, source);
        Map<String, Object> p = proposalOf(source);
        assertThat(p.get("target_type")).isEqualTo("PRICE_LIST");
        assertThat(((Number) p.get("confidence")).doubleValue()).isEqualTo(0.85, org.assertj.core.data.Offset.offset(0.001));
    }

    // ---------------------------------------------------------------- address

    @Test
    void geocodingProposesNormalizedAddressInHanoi() {
        long venue = venue("Quán Địa Chỉ " + suffix(), "12 Ng. 34 Trần Thái Tông, P. Dịch Vọng, Q. Cầu Giấy, HN 100000",
                "Dịch Vọng", null, null, null);
        geocoder.answer = q -> Optional.of(new GeoPoint(21.0336, 105.7880, "Trần Thái Tông, Dịch Vọng, Cầu Giấy",
                List.of("Phường Dịch Vọng", "Quận Cầu Giấy")));
        run(JobTypes.GEOCODE_VENUE, "venueId", venue);

        assertThat(geocoder.queries).containsExactly("12 Ngõ 34 Trần Thái Tông, Phường Dịch Vọng, Quận Cầu Giấy, Hà Nội");
        assertThat(llm.calls).isEmpty();    // clear address, no model needed
        Map<String, Object> p = proposalOfVenue(venue, "ADDRESS");
        assertThat(p.get("model")).isEqualTo("nominatim");
        String content = (String) p.get("content");
        assertThat(JsonPath.<Boolean>read(content, "$.wardMatched")).isTrue();
        assertThat(JsonPath.<Integer>read(content, "$.movedMeters")).isEqualTo(-1);
        assertThat(JsonPath.<Double>read(content, "$.lat")).isEqualTo(21.0336);
    }

    @Test
    void hardAddressAsksTheModelAndFallsBackToStreet() {
        long venue = venue("Quán Khó Tìm " + suffix(), "ngõ chợ khâm thiên gần ga", "Khâm Thiên", null, null, null);
        llm.address = raw -> new AddressResult("Ngõ Chợ Khâm Thiên, Phường Khâm Thiên, Hà Nội", "Khâm Thiên", 0.7);
        geocoder.answer = q -> Optional.of(new GeoPoint(21.0190, 105.8370, "Khâm Thiên", List.of("Khâm Thiên")));
        run(JobTypes.GEOCODE_VENUE, "venueId", venue);
        Map<String, Object> p = proposalOfVenue(venue, "ADDRESS");
        assertThat(p.get("prompt_version")).isEqualTo("normalize-address-v1");
        assertThat(JsonPath.<String>read((String) p.get("content"), "$.address"))
                .isEqualTo("Ngõ Chợ Khâm Thiên, Phường Khâm Thiên, Hà Nội");
    }

    @Test
    void geocodeOutsideHanoiFailsWithoutProposal() {
        long venue = venue("Quán Ngoài Vùng " + suffix(), "1 Lê Lợi, Quận 1", null, null, null, null);
        geocoder.answer = q -> Optional.of(new GeoPoint(10.7769, 106.7009, "Lê Lợi, Quận 1, TP Hồ Chí Minh", List.of()));
        long job = run(JobTypes.GEOCODE_VENUE, "venueId", venue);
        assertThat(owner.sql("SELECT last_error FROM jobs WHERE id = ?").param(job).query(String.class).single())
                .contains("ngoài Hà Nội");
        assertThat(count("SELECT count(*) FROM proposals WHERE venue_id = ?", venue)).isZero();
    }

    // ---------------------------------------------------------------- duplicates

    @Test
    void duplicateScanUsesRulesThenModelAndNeverRepeats() {
        String s = suffix();
        // same name (accents differ), ~50 m apart, same phone written differently: merged by rules
        long a = venue("Karaoke Box Thử Nghiệm " + s, null, null, 21.2000, 105.5000, "0911 222 " + s.substring(0, 3));
        long b = venue("Karaoke Box Thu Nghiem " + s, null, null, 21.2004, 105.5001, "+84911222" + s.substring(0, 3));
        // different names but same phone: ask the model
        long c = venue("Sao Đêm " + s, null, null, 21.2500, 105.5500, "0988 777 " + s.substring(0, 3));
        long d = venue("Night Star Music", null, null, 21.2600, 105.5600, "0988777" + s.substring(0, 3));
        // two different venues side by side, different phones: skipped, no model call
        venue("Alpha Qwz " + s, null, null, 21.3000, 105.6000, null);
        venue("Zeta Karaoke Hjk", null, null, 21.3002, 105.6001, null);
        // only "Music Box" in common (every venue has it): different venues, no model call
        venue("Seoul Music Box", null, null, 21.3500, 105.6500, null);
        venue("Vibing Music Box", null, null, 21.3502, 105.6499, null);
        venue("Lici MusicBox", null, null, 21.3501, 105.6501, null);
        // similar names (shared place name), different phones, model says same: proposed with capped confidence
        long e = venue("Gamma Zone Phùng Khoang", null, null, 21.4000, 105.7000, "0901 000 " + s.substring(0, 3));
        long f = venue("Sing Delta Phùng Khoang", null, null, 21.4001, 105.7001, "0902 000 " + s.substring(0, 3));
        llm.duplicate = (x, y) -> new DuplicateVerdict(x.name().startsWith("Sao Đêm") || y.name().startsWith("Sao Đêm")
                || x.name().startsWith("Gamma"), x.name().startsWith("Gamma") ? 0.95 : 0.8, "Cùng quán");

        run(JobTypes.SCAN_DUPLICATES, null, null);

        Map<String, Object> rules = merge(a, b);
        assertThat(rules.get("model")).isEqualTo("rules");
        assertThat(((Number) rules.get("confidence")).doubleValue()).isEqualTo(0.95, org.assertj.core.data.Offset.offset(0.001));
        assertThat(JsonPath.<Integer>read((String) rules.get("content"), "$.keepId")).isEqualTo((int) Math.min(a, b));
        Map<String, Object> judged = merge(c, d);
        assertThat(judged.get("prompt_version")).isEqualTo("judge-duplicate-v1");
        assertThat(((Number) judged.get("confidence")).doubleValue()).isEqualTo(0.8, org.assertj.core.data.Offset.offset(0.001));
        assertThat(((Number) merge(e, f).get("confidence")).doubleValue())
                .isEqualTo(0.6, org.assertj.core.data.Offset.offset(0.001));
        assertThat(llm.calls).noneMatch(call -> call.contains("Alpha Qwz") || call.contains("Seoul Music Box"));
        long llmCalls = llm.calls.size();

        // rescan: no duplicate proposals, no repeat model calls for proposed pairs
        run(JobTypes.SCAN_DUPLICATES, null, null);
        assertThat(count("SELECT count(*) FROM proposals WHERE target_type = 'MERGE' AND venue_id IN (?, ?)",
                Math.min(a, b), Math.min(c, d))).isEqualTo(2);
        assertThat(llm.calls.stream().filter(call -> call.contains("Sao Đêm"))).hasSize(1);
        assertThat(llm.calls.size()).isLessThanOrEqualTo((int) llmCalls * 2);
    }

    @Test
    void chainBranchesSharingAHotlineAreNotDuplicates() {
        String s = suffix();
        long chain = owner.sql("INSERT INTO chains (name, normalized_name, slug) VALUES (?, ?, ?) RETURNING id")
                .params("Chuỗi Thử " + s, "chuoi thu " + s, "chuoi-thu-" + s).query(Long.class).single();
        long a = venue("Chuỗi Thử " + s + " CS1", null, null, 21.1000, 105.7000, "1900 1234 " + s.substring(0, 2));
        long b = venue("Chuỗi Thử " + s + " CS2", null, null, 21.1500, 105.7500, "19001234" + s.substring(0, 2));
        owner.sql("UPDATE venues SET chain_id = ? WHERE id IN (?, ?)").params(chain, a, b).update();
        llm.duplicate = (x, y) -> new DuplicateVerdict(false, 0.9, "khác");
        run(JobTypes.SCAN_DUPLICATES, null, null);
        assertThat(count("SELECT count(*) FROM proposals WHERE target_type = 'MERGE' AND venue_id IN (?, ?)", a, b))
                .isZero();
    }

    // ---------------------------------------------------------------- permissions

    @Test
    void workerRoleCannotWriteOfficialDataOrApprove() {
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO price_lists (venue_id, origin, confirmed_at) VALUES (?, 'AI', current_date)""")
                .param(lici).update()).isInstanceOf(DataAccessException.class).hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> jdbc.sql("UPDATE venues SET name = 'x' WHERE id = ?").param(lici).update())
                .isInstanceOf(DataAccessException.class).hasStackTraceContaining("permission denied");

        long proposal = jdbc.sql("""
                INSERT INTO proposals (venue_id, target_type, content, model, prompt_version, input_hash)
                VALUES (?, 'EVENT', '{}', 'fake-model', 'test', ?) RETURNING id""")
                .params(lici, UUID.randomUUID().toString()).query(Long.class).single();
        // cannot write reviewer_id, so the CHECK blocks self-approval
        assertThatThrownBy(() -> jdbc.sql("UPDATE proposals SET status = 'APPROVED' WHERE id = ?").param(proposal)
                .update()).isInstanceOf(DataAccessException.class).hasStackTraceContaining("check constraint");
        assertThatThrownBy(() -> jdbc.sql("UPDATE proposals SET reviewer_id = 1 WHERE id = ?").param(proposal)
                .update()).isInstanceOf(DataAccessException.class).hasStackTraceContaining("permission denied");
    }

    // ---------------------------------------------------------------- helpers

    private long imageSource(long venueId, byte[] image) {
        String key = "sources/test/" + UUID.randomUUID() + ".png";
        storage.put(key, image, "image/png");
        return jdbc.sql("""
                INSERT INTO sources (venue_id, kind, channel, file_key, posted_at)
                VALUES (?, 'IMAGE', 'ADMIN_UPLOAD', ?, '2026-12-01T10:00:00+07:00') RETURNING id""")
                .params(venueId, key).query(Long.class).single();
    }

    private long postSource(long venueId, String text, String postedAt) {
        return jdbc.sql("""
                INSERT INTO sources (venue_id, kind, channel, content_text, posted_at)
                VALUES (?, 'POST', 'ADMIN_UPLOAD', ?, CAST(? AS timestamptz)) RETURNING id""")
                .params(venueId, text, postedAt).query(Long.class).single();
    }

    private long venue(String name, String address, String ward, Double lat, Double lng, String phone) {
        String slug = "test-" + UUID.randomUUID().toString().substring(0, 8);
        return owner.sql("""
                INSERT INTO venues (name, slug, address_raw, ward, phone, location)
                VALUES (:name, :slug, :address, :ward, :phone,
                        CASE WHEN CAST(:lat AS float8) IS NULL THEN NULL
                             ELSE ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography END)
                RETURNING id""")
                .param("name", name).param("slug", slug).param("address", address).param("ward", ward)
                .param("phone", phone).param("lat", lat).param("lng", lng)
                .query(Long.class).single();
    }

    private long run(String type, long sourceId) {
        return run(type, "sourceId", sourceId);
    }

    private long run(String type, String key, Object value) {
        long job = queue.enqueue(type, key == null ? Map.of() : Map.of(key, value), null).orElseThrow();
        runner.runPending();
        return job;
    }

    private Map<String, Object> proposalOf(long sourceId) {
        return jdbc.sql("""
                SELECT target_type, status, model, prompt_version, base_version, target_id, confidence, content::text AS content
                FROM proposals WHERE source_id = ? ORDER BY id LIMIT 1""").param(sourceId).query().singleRow();
    }

    private Map<String, Object> proposalOfVenue(long venueId, String type) {
        return jdbc.sql("""
                SELECT model, prompt_version, confidence, content::text AS content
                FROM proposals WHERE venue_id = ? AND target_type = ?""").params(venueId, type).query().singleRow();
    }

    private Map<String, Object> merge(long x, long y) {
        return jdbc.sql("""
                SELECT model, prompt_version, confidence, content::text AS content FROM proposals
                WHERE target_type = 'MERGE' AND input_hash = ?""")
                .param("merge:" + Math.min(x, y) + ":" + Math.max(x, y)).query().singleRow();
    }

    private String sourceResult(long sourceId) {
        return jdbc.sql("SELECT result FROM sources WHERE id = ?").param(sourceId).query(String.class).single();
    }

    private int dataVersion(long venueId) {
        return jdbc.sql("SELECT data_version FROM venues WHERE id = ?").param(venueId).query(Integer.class).single();
    }

    private long count(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query(Long.class).single();
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 6).replaceAll("[a-f]", "7");
    }
}
