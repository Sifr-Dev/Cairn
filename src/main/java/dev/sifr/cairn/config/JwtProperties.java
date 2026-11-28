package dev.sifr.cairn.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * JWT issuer settings. The default development secret is intentionally obvious;
 * {@code application-prod.yml} refuses to start with it.
 */
@Validated
@ConfigurationProperties("cairn.security.jwt")
public record JwtProperties(
        @NotBlank @Size(min = 32, message = "JWT secret must be at least 32 bytes") String secret,
        @NotBlank String issuer,
        Duration ttl) {

    public JwtProperties {
        ttl = ttl == null ? Duration.ofMinutes(15) : ttl;
    }
}
