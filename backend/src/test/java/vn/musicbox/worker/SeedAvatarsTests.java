package vn.musicbox.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

import vn.musicbox.InMemoryFileStorage;
import vn.musicbox.ingestion.worker.SeedAvatars;
import vn.musicbox.ingestion.worker.SeedAvatars.Result;

/** Dev seed of fanpage pictures: fills empty pages, replaces older pictures, keeps newer ones. */
@WorkerIntegrationTest
class SeedAvatarsTests {

    private static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 9, 8, 7, 6 };
    private static final OffsetDateTime COLLECTED = OffsetDateTime.of(2026, 12, 12, 14, 30, 0, 0, ZoneOffset.ofHours(7));

    @Autowired
    JdbcClient jdbc;     // role musicbox_worker

    @Autowired
    InMemoryFileStorage storage;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    PostgreSQLContainer postgres;

    @TempDir
    Path dir;

    private JdbcClient owner;
    private List<Map<String, Object>> pages;

    @BeforeEach
    void setUp() {
        owner = WorkerSupport.owner(postgres);
        pages = owner.sql("""
                SELECT vp.id, v.slug FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                ORDER BY vp.id LIMIT 3""").query().listOfRows();
        owner.sql("UPDATE venue_pages SET avatar_key = NULL, avatar_checked_at = NULL WHERE id = ?").param(id(0)).update();
        setAvatar(1, "avatars/old.jpg", COLLECTED.minusDays(1));
        setAvatar(2, "avatars/newer.jpg", COLLECTED.plusDays(3));
    }

    @AfterEach
    void tearDown() {
        owner.sql("UPDATE venue_pages SET avatar_key = NULL, avatar_checked_at = NULL WHERE id IN (?, ?, ?)")
                .params(id(0), id(1), id(2)).update();
    }

    @Test
    void newerPictureWinsAndASecondRunChangesNothing() throws IOException {
        Files.write(dir.resolve("a.jpg"), JPEG);
        Files.write(dir.resolve("b.jpg"), JPEG);
        Files.write(dir.resolve("c.jpg"), JPEG);
        Files.writeString(dir.resolve("bad.jpg"), "not an image");
        manifest(slug(0) + ",a.jpg," + COLLECTED,
                slug(1) + ",b.jpg," + COLLECTED,
                slug(2) + ",c.jpg," + COLLECTED,
                "khong-co-quan-nay,a.jpg," + COLLECTED,
                slug(0) + ",missing.jpg," + COLLECTED,
                slug(0) + ",../outside.jpg," + COLLECTED);

        Result first = seed().load(dir);
        assertThat(first).isEqualTo(new Result(1, 1, 3));

        String filled = avatarKey(0);
        assertThat(filled).startsWith("avatars/").endsWith(".jpg");
        assertThat(storage.get(filled).bytes()).isEqualTo(JPEG);
        assertThat(checkedAt(0)).isEqualTo(COLLECTED.toInstant());
        String replaced = avatarKey(1);
        assertThat(replaced).isNotEqualTo("avatars/old.jpg");
        assertThat(storage.contains("avatars/old.jpg")).isFalse();
        assertThat(storage.contains(replaced)).isTrue();
        assertThat(avatarKey(2)).isEqualTo("avatars/newer.jpg");
        assertThat(storage.contains("avatars/newer.jpg")).isTrue();

        manifest(slug(0) + ",bad.jpg," + COLLECTED.plusDays(10));
        assertThat(seed().load(dir)).isEqualTo(new Result(0, 0, 1));
        assertThat(avatarKey(0)).isEqualTo(filled);

        manifest(slug(0) + ",a.jpg," + COLLECTED, slug(1) + ",b.jpg," + COLLECTED);
        assertThat(seed().load(dir)).isEqualTo(new Result(0, 0, 0));
        assertThat(avatarKey(0)).isEqualTo(filled);
        assertThat(avatarKey(1)).isEqualTo(replaced);
    }

    @Test
    void manifestWithoutHeaderIsIgnored() throws IOException {
        Files.write(dir.resolve("a.jpg"), JPEG);
        Files.writeString(dir.resolve("avatars.csv"), slug(0) + ",a.jpg," + COLLECTED + "\n");
        assertThat(seed().load(dir)).isEqualTo(new Result(0, 0, 0));
        assertThat(avatarKey(0)).isNull();
    }

    private SeedAvatars seed() {
        return new SeedAvatars(jdbc, storage, tx, dir);
    }

    private void manifest(String... lines) throws IOException {
        Files.writeString(dir.resolve("avatars.csv"), "slug,file,collected_at\n" + String.join("\n", lines) + "\n",
                StandardCharsets.UTF_8);
    }

    private void setAvatar(int i, String key, OffsetDateTime at) {
        storage.put(key, JPEG, "image/jpeg");
        owner.sql("UPDATE venue_pages SET avatar_key = ?, avatar_checked_at = ? WHERE id = ?").params(key, at, id(i)).update();
    }

    private long id(int i) {
        return ((Number) pages.get(i).get("id")).longValue();
    }

    private String slug(int i) {
        return (String) pages.get(i).get("slug");
    }

    private String avatarKey(int i) {
        return owner.sql("SELECT avatar_key FROM venue_pages WHERE id = ?").param(id(i)).query(String.class).optional().orElse(null);
    }

    private java.time.Instant checkedAt(int i) {
        return owner.sql("SELECT avatar_checked_at FROM venue_pages WHERE id = ?").param(id(i))
                .query(OffsetDateTime.class).single().toInstant();
    }
}
