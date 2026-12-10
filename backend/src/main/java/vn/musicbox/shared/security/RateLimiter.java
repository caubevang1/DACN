package vn.musicbox.shared.security;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts events per key in fixed time windows. Kept in memory: enough for the single API server, and a restart
 * only resets the counts.
 */
public final class RateLimiter {

    private static final int MAX_KEYS = 10_000;

    private record Slot(long window, int count) {
    }

    private final Clock clock;
    private final int limit;
    private final Duration window;
    private final Map<String, Slot> slots = new ConcurrentHashMap<>();

    public RateLimiter(Clock clock, int limit, Duration window) {
        this.clock = clock;
        this.limit = limit;
        this.window = window;
    }

    /** Counts one event; false when it goes over the limit. */
    public boolean allow(String key) {
        long now = currentWindow();
        if (slots.size() > MAX_KEYS) {
            slots.values().removeIf(s -> s.window() != now);
        }
        return slots.merge(String.valueOf(key), new Slot(now, 1),
                (old, one) -> old.window() == now ? new Slot(now, old.count() + 1) : one).count() <= limit;
    }

    /** Whether the limit is used up, without counting. */
    public boolean exhausted(String key) {
        Slot s = slots.get(String.valueOf(key));
        return s != null && s.window() == currentWindow() && s.count() >= limit;
    }

    public void forget(String key) {
        slots.remove(String.valueOf(key));
    }

    public void clear() {
        slots.clear();
    }

    private long currentWindow() {
        return Math.floorDiv(clock.millis(), window.toMillis());
    }
}
