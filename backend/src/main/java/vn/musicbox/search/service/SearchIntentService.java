package vn.musicbox.search.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import jakarta.annotation.PreDestroy;
import vn.musicbox.llm.LlmGateway;
import vn.musicbox.llm.LlmResults.SearchIntentResult;
import vn.musicbox.search.dto.SearchDtos.ParseResult;
import vn.musicbox.search.dto.SearchDtos.SearchFilters;
import vn.musicbox.venue.service.VenueQueryService;

/**
 * Sentence search: rules first; the model only when the rules leave words they do not understand,
 * with a hard timeout, a per-client rate limit and a cache. Model output is checked against an allow list
 * (real wards, sane ranges) and never becomes SQL: the result is just query parameters for GET /api/venues.
 */
@Service
public class SearchIntentService {

    public static final String RULES = "RULES";
    public static final String AI = "AI";
    public static final String KEYWORD = "KEYWORD";

    static final int AI_CALLS_PER_MINUTE = 20;
    static final int CACHE_SIZE = 1000;
    static final Duration CACHE_TTL = Duration.ofHours(6);
    static final Duration WARDS_TTL = Duration.ofMinutes(10);
    static final int MAX_DAYS_AHEAD = 30;

    private static final Logger log = LoggerFactory.getLogger(SearchIntentService.class);
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final Set<String> SORTS = Set.of("price", "distance");

    private record Cached(ParseResult result, LocalDateTime expires) {
    }

    private record Rules(List<String> wards, QueryParser parser, LocalDateTime loaded) {
    }

    private final VenueQueryService venues;
    private final LlmGateway llm;
    private final Clock clock;
    private final Duration aiTimeout;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<String, long[]> calls = new ConcurrentHashMap<>();   // client -> {minute, count}
    private final Map<String, Cached> cache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Cached> eldest) {
            return size() > CACHE_SIZE;
        }
    };
    private volatile Rules rules;

    public SearchIntentService(VenueQueryService venues, LlmGateway llm, Clock clock,
            @Value("${musicbox.search.ai-timeout:3s}") Duration aiTimeout) {
        this.venues = venues;
        this.llm = llm;
        this.clock = clock;
        this.aiTimeout = aiTimeout;
    }

    @PreDestroy
    void close() {
        executor.shutdownNow();
    }

    public ParseResult parse(String text, String client) {
        String sentence = text.strip();
        LocalDateTime now = LocalDateTime.now(clock);
        Rules r = rules(now);
        QueryParser.Parsed parsed = r.parser().parse(sentence, now);
        SearchFilters ruled = parsed.filters();

        if (parsed.understood().isEmpty() && looksLikeAName(sentence)) {
            return new ParseResult(SearchFilters.EMPTY.withQ(sentence), List.of(), KEYWORD);
        }
        if (parsed.leftover().isEmpty()) {
            return new ParseResult(ruled, QueryParser.chips(ruled, now.toLocalDate()), RULES);
        }

        ParseResult fallback = new ParseResult(ruled.withQ(parsed.leftover()),
                QueryParser.chips(ruled, now.toLocalDate()), KEYWORD);
        String key = TextNorm.norm(sentence) + "|" + now.toLocalDate();
        ParseResult hit = cached(key, now);
        if (hit != null) {
            return hit;
        }
        if (!allow(client, now)) {
            return fallback;
        }
        SearchIntentResult ai;
        CompletableFuture<SearchIntentResult> call = CompletableFuture.supplyAsync(
                () -> llm.parseSearch(sentence, r.wards(), now), executor);
        try {
            ai = call.get(aiTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            call.cancel(true);
            log.info("Search model timed out after {} ms", aiTimeout.toMillis());
            return fallback;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fallback;
        } catch (Exception e) {
            log.warn("Search model failed: {}", e.getCause() == null ? e.getMessage() : e.getCause().getMessage());
            return fallback;
        }
        if (ai == null) {
            return fallback;
        }
        SearchFilters checked = check(ai, r.wards(), now.toLocalDate());
        if (checked.equals(SearchFilters.EMPTY)) {
            put(key, fallback, now);      // nothing usable from the model: the leftover words become a name search
            return fallback;
        }
        SearchFilters merged = merge(ruled, checked);
        ParseResult result = new ParseResult(merged, QueryParser.chips(merged, now.toLocalDate()), AI);
        put(key, result, now);
        return result;
    }

    /** One to four words without digits and nothing understood: a venue or street name. */
    private static boolean looksLikeAName(String s) {
        return s.split("\\s+").length <= 4 && s.chars().noneMatch(Character::isDigit);
    }

    /** Allow list for model output; anything outside it is dropped, not repaired. */
    static SearchFilters check(SearchIntentResult ai, List<String> wards, LocalDate today) {
        String ward = null;
        if (ai.ward() != null) {
            String n = TextNorm.norm(ai.ward().replaceFirst("(?i)^\\s*(phường|phuong|quận|quan)\\s+", ""));
            ward = wards.stream().filter(w -> TextNorm.norm(w).equals(n)).findFirst().orElse(null);
        }
        Integer people = ai.people() != null && ai.people() >= 1 && ai.people() <= 50 ? ai.people() : null;
        Integer min = price(ai.minPrice());
        Integer max = price(ai.maxPrice());
        if (min != null && max != null && min > max) {
            min = null;
        }
        LocalDate date = null;
        if (ai.date() != null) {
            try {
                LocalDate d = LocalDate.parse(ai.date());
                date = d.isBefore(today) || d.isAfter(today.plusDays(MAX_DAYS_AHEAD)) ? null : d;
            } catch (DateTimeParseException e) {
                date = null;
            }
        }
        LocalTime from = time(ai.from());
        LocalTime to = time(ai.to());
        if (from == null) {
            to = null;
        } else {
            if (to == null || to.equals(from)) {
                to = from.plusHours(2);
            }
            if (date == null) {
                date = today;
            }
        }
        String sort = ai.sort() != null && SORTS.contains(ai.sort()) ? ai.sort() : null;
        Boolean nearMe = Boolean.TRUE.equals(ai.nearMe()) || "distance".equals(sort) ? Boolean.TRUE : null;
        String q = ai.keywords() == null || ai.keywords().isBlank() ? null : ai.keywords().strip();
        if (q != null && q.length() > 100) {
            q = q.substring(0, 100);
        }
        return new SearchFilters(q, ward, people, min, max, date,
                from == null ? null : from.format(HM), to == null ? null : to.format(HM),
                Boolean.TRUE.equals(ai.openNow()) ? Boolean.TRUE : null, nearMe, sort);
    }

    private static Integer price(Integer v) {
        return v != null && v >= 10_000 && v <= 2_000_000 ? v : null;
    }

    private static LocalTime time(String s) {
        if (s == null) {
            return null;
        }
        try {
            LocalTime t = LocalTime.parse(s.strip(), HM);
            return t.withMinute(t.getMinute() < 30 ? 0 : 30);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** Rules win on every field they set; the time window comes from one side only. */
    static SearchFilters merge(SearchFilters rules, SearchFilters ai) {
        boolean ruleWindow = rules.from() != null;
        return new SearchFilters(
                first(rules.q(), ai.q()),
                first(rules.ward(), ai.ward()),
                first(rules.people(), ai.people()),
                first(rules.minPrice(), ai.minPrice()),
                first(rules.maxPrice(), ai.maxPrice()),
                ruleWindow || rules.date() != null ? rules.date() : ai.date(),
                ruleWindow ? rules.from() : ai.from(),
                ruleWindow ? rules.to() : ai.to(),
                first(rules.openNow(), ai.openNow()),
                first(rules.nearMe(), ai.nearMe()),
                first(rules.sort(), ai.sort()));
    }

    private static <T> T first(T a, T b) {
        return a != null ? a : b;
    }

    private Rules rules(LocalDateTime now) {
        Rules r = rules;
        if (r == null || r.loaded().plus(WARDS_TTL).isBefore(now)) {
            List<String> wards = venues.wards().stream().map(w -> w.ward()).filter(Objects::nonNull).toList();
            r = new Rules(wards, new QueryParser(wards), now);
            rules = r;
        }
        return r;
    }

    private ParseResult cached(String key, LocalDateTime now) {
        synchronized (cache) {
            Cached c = cache.get(key);
            if (c == null || c.expires().isBefore(now)) {
                cache.remove(key);
                return null;
            }
            return c.result();
        }
    }

    private void put(String key, ParseResult result, LocalDateTime now) {
        synchronized (cache) {
            cache.put(key, new Cached(result, now.plus(CACHE_TTL)));
        }
    }

    /** Fixed one-minute window per client; over the limit the search falls back to keywords. */
    private boolean allow(String client, LocalDateTime now) {
        long minute = now.atZone(clock.getZone()).toEpochSecond() / 60;
        if (calls.size() > 10_000) {
            calls.values().removeIf(v -> v[0] != minute);
        }
        long[] slot = calls.compute(client == null ? "?" : client, (k, v) -> {
            if (v == null || v[0] != minute) {
                return new long[] { minute, 1 };
            }
            v[1]++;
            return v;
        });
        return slot[1] <= AI_CALLS_PER_MINUTE;
    }

    /** Test hook. */
    public void reset() {
        synchronized (cache) {
            cache.clear();
        }
        calls.clear();
        rules = null;
    }
}
