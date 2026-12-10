package vn.musicbox.ingestion.worker;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.storage.FileCleanup;
import vn.musicbox.shared.storage.FileStorage;
import vn.musicbox.shared.storage.Images;

/**
 * Dev seed of fanpage profile pictures: {@code avatars.csv} ({@code slug,file,collected_at}) next to the images.
 * A picture fills {@code venue_pages.avatar_key} when the page has none or its picture was checked before
 * {@code collected_at}; newer pictures fetched by {@link PageAvatarHandler} are kept. The checked time becomes
 * {@code collected_at}, so a second run changes nothing and the monthly refresh counts from that time.
 */
@Component
@Profile("worker")
@ConditionalOnProperty("musicbox.seed.avatars-dir")
public class SeedAvatars {

    static final String MANIFEST = "avatars.csv";

    private static final Logger log = LoggerFactory.getLogger(SeedAvatars.class);

    public record Result(int filled, int replaced, int skipped) {
    }

    private enum Outcome { FILLED, REPLACED, KEPT, SKIPPED }

    private record Page(long id, String avatarKey) {
    }

    private final JdbcClient jdbc;
    private final FileStorage storage;
    private final TransactionTemplate tx;
    private final Path dir;

    public SeedAvatars(JdbcClient jdbc, FileStorage storage, TransactionTemplate tx,
            @Value("${musicbox.seed.avatars-dir}") Path dir) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.tx = tx;
        this.dir = dir;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        if (!Files.isRegularFile(dir.resolve(MANIFEST))) {
            log.warn("Seed avatars skipped: no {} in {}", MANIFEST, dir.toAbsolutePath());
            return;
        }
        try {
            Result r = load(dir);
            log.info("Seed avatars: {} filled, {} replaced, {} skipped", r.filled(), r.replaced(), r.skipped());
        } catch (RuntimeException e) {
            // a seed problem (file store down, bad file) must not stop the worker
            log.warn("Seed avatars failed: {}", e.toString());
        }
    }

    /** Applies the manifest in {@code folder}; each line is its own transaction. */
    public Result load(Path folder) {
        List<String> lines;
        try {
            lines = Files.readAllLines(folder.resolve(MANIFEST), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (lines.isEmpty() || !lines.get(0).strip().replace("﻿", "").equals("slug,file,collected_at")) {
            log.warn("Seed avatars skipped: {} must start with slug,file,collected_at", MANIFEST);
            return new Result(0, 0, 0);
        }
        int filled = 0;
        int replaced = 0;
        int skipped = 0;
        for (String line : lines.subList(1, lines.size())) {
            if (line.isBlank()) {
                continue;
            }
            switch (apply(folder, line.strip())) {
                case FILLED -> filled++;
                case REPLACED -> replaced++;
                case SKIPPED -> skipped++;
                case KEPT -> {
                }
            }
        }
        return new Result(filled, replaced, skipped);
    }

    private Outcome apply(Path folder, String line) {
        String[] cols = line.split(",", -1);
        if (cols.length != 3) {
            log.warn("Seed avatar line skipped (expected 3 columns): {}", line);
            return Outcome.SKIPPED;
        }
        String slug = cols[0].strip();
        Path file = folder.resolve(cols[1].strip()).normalize();
        OffsetDateTime collectedAt;
        try {
            collectedAt = OffsetDateTime.parse(cols[2].strip());
        } catch (DateTimeParseException e) {
            log.warn("Seed avatar {} skipped: bad collected_at {}", slug, cols[2]);
            return Outcome.SKIPPED;
        }
        if (!file.startsWith(folder.normalize()) || !Files.isRegularFile(file)) {
            log.warn("Seed avatar {} skipped: no file {}", slug, cols[1]);
            return Outcome.SKIPPED;
        }
        return tx.execute(s -> {
            Page page = jdbc.sql("""
                    SELECT vp.id, vp.avatar_key FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id
                    WHERE v.slug = :slug
                      AND (vp.avatar_key IS NULL OR vp.avatar_checked_at IS NULL OR vp.avatar_checked_at < :at)
                    FOR UPDATE OF vp
                    """)
                    .param("slug", slug).param("at", collectedAt)
                    .query((rs, i) -> new Page(rs.getLong("id"), rs.getString("avatar_key")))
                    .optional().orElse(null);
            if (page == null) {
                return known(slug) ? Outcome.KEPT : skippedUnknown(slug);
            }
            byte[] bytes;
            String mime;
            try {
                bytes = Files.readAllBytes(file);
                mime = Images.type(bytes);
            } catch (IOException | ApiException e) {
                log.warn("Seed avatar {} skipped: {} is not a readable image", slug, file.getFileName());
                return Outcome.SKIPPED;
            }
            String key = Images.store(storage, "avatars", bytes, mime);
            FileCleanup.deleteOnRollback(storage, key);
            jdbc.sql("UPDATE venue_pages SET avatar_key = :key, avatar_checked_at = :at WHERE id = :id")
                    .param("key", key).param("at", collectedAt).param("id", page.id())
                    .update();
            FileCleanup.deleteAfterCommit(storage, page.avatarKey());
            return page.avatarKey() == null ? Outcome.FILLED : Outcome.REPLACED;
        });
    }

    /** Whether the venue has a fanpage row (its picture is just newer than the seed). */
    private boolean known(String slug) {
        return jdbc.sql("SELECT count(*) FROM venue_pages vp JOIN venues v ON v.id = vp.venue_id WHERE v.slug = ?")
                .param(slug).query(Long.class).single() > 0;
    }

    private static Outcome skippedUnknown(String slug) {
        log.warn("Seed avatar {} skipped: no venue with a fanpage has this slug", slug);
        return Outcome.SKIPPED;
    }
}
