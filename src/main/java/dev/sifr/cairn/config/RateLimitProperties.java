package dev.sifr.cairn.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Per-instance token bucket. Limits are enforced per authenticated principal, or
 * per remote address for unauthenticated clients.
 */
@ConfigurationProperties("cairn.rate-limit")
public record RateLimitProperties(
        boolean enabled,
        int requestsPerMinute,
        int burst,
        boolean trustForwardedHeaders) {

    public RateLimitProperties {
        requestsPerMinute = requestsPerMinute <= 0 ? 120 : requestsPerMinute;
        burst = burst <= 0 ? Math.max(requestsPerMinute, 1) : burst;
    }
}
