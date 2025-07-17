package dev.sifr.cairn.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Browser origins allowed to call the API. Empty by default: a service-to-service
 * registry should not be reachable from arbitrary web origins.
 */
@ConfigurationProperties("cairn.cors")
public record CorsProperties(List<String> allowedOrigins) {

    public CorsProperties {
        allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
    }
}
