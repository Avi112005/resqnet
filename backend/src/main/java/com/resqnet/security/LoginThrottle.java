package com.resqnet.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Limits password guessing: after {@value #MAX_FAILURES} failed sign-ins for one username within
 * {@link #WINDOW}, that username is locked for the rest of the window, even with the right password.
 *
 * <p>Counts are kept in memory, which is correct for a single backend instance (the free hosting plan). With
 * several instances, move them to a shared store (e.g. Redis or a database table).</p>
 */
@Component
public class LoginThrottle {
    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);

    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginThrottle() {
        this(Clock.systemUTC());
    }

    LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    /** Minutes until the username may try again, or 0 when it is not locked. */
    public long lockedForMinutes(String username) {
        Deque<Instant> d = recent(key(username));
        if (d == null || d.size() < MAX_FAILURES) return 0;
        Duration left = Duration.between(clock.instant(), d.peekFirst().plus(WINDOW));
        return Math.max(1, (left.toSeconds() + 59) / 60);
    }

    public void recordFailure(String username) {
        Deque<Instant> d = failures.computeIfAbsent(key(username), k -> new ArrayDeque<>());
        synchronized (d) {
            d.addLast(clock.instant());
            while (d.size() > MAX_FAILURES) d.removeFirst();
        }
    }

    public void recordSuccess(String username) {
        failures.remove(key(username));
    }

    private Deque<Instant> recent(String key) {
        Deque<Instant> d = failures.get(key);
        if (d == null) return null;
        synchronized (d) {
            Instant cutoff = clock.instant().minus(WINDOW);
            while (!d.isEmpty() && d.peekFirst().isBefore(cutoff)) d.removeFirst();
            if (d.isEmpty()) failures.remove(key, d);
            return d;
        }
    }

    private static String key(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }
}
