package dev.sifr.cairn.security;

import dev.sifr.cairn.api.ProblemWriter;
import dev.sifr.cairn.config.RateLimitProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Per-instance token bucket. Runs inside the security chain after authorisation, so
 * the bucket key is the authenticated client when one is present.
 *
 * <p>This is admission control, not a quota system: buckets live in process memory
 * and reset on restart, so N replicas allow N times the configured rate. See
 * {@code docs/OPERATIONS.md}.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private static final long IDLE_EVICTION_NANOS = 10L * 60L * 1_000_000_000L;
    private static final int MAX_TRACKED_KEYS = 10_000;

    private final RateLimitProperties properties;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public RateLimitFilter(RateLimitProperties properties) {
        this.properties = properties;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!properties.enabled()) {
            return true;
        }
        String path = request.getRequestURI();
        return path.startsWith("/actuator") || path.startsWith("/v3/api-docs") || path.startsWith("/swagger-ui");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String key = key(request);
        Bucket bucket = buckets.computeIfAbsent(key, ignored -> new Bucket(properties.burst()));
        Decision decision = bucket.tryConsume(properties.requestsPerMinute());

        response.setHeader("X-RateLimit-Limit", Integer.toString(properties.requestsPerMinute()));
        response.setHeader("X-RateLimit-Remaining", Integer.toString(decision.remaining()));
        if (!decision.allowed()) {
            response.setHeader("Retry-After", Integer.toString(decision.retryAfterSeconds()));
            ProblemWriter.write(request, response, 429, "Too Many Requests",
                    "rate limit exceeded; retry after " + decision.retryAfterSeconds() + " seconds");
            return;
        }
        chain.doFilter(request, response);
    }

    private String key(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getPrincipal())) {
            return "principal:" + authentication.getName();
        }
        if (properties.trustForwardedHeaders()) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return "ip:" + forwarded.split(",")[0].trim();
            }
        }
        return "ip:" + request.getRemoteAddr();
    }

    private void evictIdle(long nowNanos) {
        if (buckets.size() <= MAX_TRACKED_KEYS) {
            return;
        }
        buckets.entrySet().removeIf(entry -> nowNanos - entry.getValue().lastRefillNanos > IDLE_EVICTION_NANOS);
    }

    private final class Bucket {
        private double tokens;
        private long lastRefillNanos;

        private Bucket(int capacity) {
            this.tokens = capacity;
            this.lastRefillNanos = System.nanoTime();
        }

        private synchronized Decision tryConsume(int perMinute) {
            long now = System.nanoTime();
            double perSecond = perMinute / 60.0;
            double refilled = (now - lastRefillNanos) / 1_000_000_000.0 * perSecond;
            if (refilled > 0) {
                tokens = Math.min(properties.burst(), tokens + refilled);
                lastRefillNanos = now;
            }
            if (tokens >= 1.0) {
                tokens -= 1.0;
                evictIdle(now);
                return new Decision(true, (int) Math.floor(tokens), 0);
            }
            int retryAfter = (int) Math.max(1, Math.ceil((1.0 - tokens) / perSecond));
            return new Decision(false, 0, retryAfter);
        }
    }

    private record Decision(boolean allowed, int remaining, int retryAfterSeconds) {
    }
}
