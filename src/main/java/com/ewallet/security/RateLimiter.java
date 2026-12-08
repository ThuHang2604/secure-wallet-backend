package com.ewallet.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.ewallet.config.RateLimitSettings.Limit;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Token buckets held in memory: each instance of the application counts on its own, and a restart
 * forgets everything. A bucket is stored as the moment it will be full again.
 */
@Component
public class RateLimiter {

    // Enough for real traffic; past it the least recently used bucket is forgotten
    private static final int MAX_BUCKETS = 100_000;

    private final Clock clock;
    private final Map<String, Instant> fullAt;

    @Autowired
    public RateLimiter(Clock clock) {
        this(clock, MAX_BUCKETS);
    }

    RateLimiter(Clock clock, int maxBuckets) {
        this.clock = clock;
        this.fullAt = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Instant> eldest) {
                return size() > maxBuckets;
            }
        };
    }

    /** Takes one request from the bucket. Returns how long to wait if it is empty. */
    public synchronized Optional<Duration> tryAcquire(String bucket, Limit limit) {
        Instant now = clock.instant();
        Instant full = fullAt.getOrDefault(bucket, now);
        Instant next = (full.isAfter(now) ? full : now).plus(limit.window().dividedBy(limit.requests()));
        Duration excess = Duration.between(now, next).minus(limit.window());
        if (excess.isPositive()) {
            return Optional.of(excess); // a refused request costs nothing, so waiting always works
        }
        fullAt.put(bucket, next);
        return Optional.empty();
    }

    /** Empties every bucket's history. For tests. */
    public synchronized void reset() {
        fullAt.clear();
    }

    /**
     * The address that connected. X-Forwarded-For is ignored because any client can send it; behind a
     * proxy, set server.forward-headers-strategy so that this is the real client.
     */
    public static String clientOf(HttpServletRequest request) {
        return network(request.getRemoteAddr());
    }

    // One subscriber usually holds a whole IPv6 /64, so counting single addresses would limit nothing
    static String network(String address) {
        if (address.indexOf(':') < 0) {
            return address;
        }
        try {
            // A literal address is parsed, not looked up
            byte[] bytes = InetAddress.getByName(address).getAddress();
            return bytes.length == 16 ? HexFormat.of().formatHex(bytes, 0, 8) + "/64" : address;
        } catch (UnknownHostException e) {
            return address;
        }
    }
}
