package dev.sifr.cairn.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Clients the embedded issuer will mint tokens for. This exists so the service is
 * operable and testable on its own; a deployment that already has an identity
 * provider should not use it (see README).
 */
@Validated
@ConfigurationProperties("cairn.security")
public record SecurityProperties(@NotEmpty List<@Valid Client> clients) {

    public record Client(
            @NotBlank String id,
            @NotBlank String secret,
            @NotEmpty List<String> roles) {
    }

    public Client find(String clientId) {
        return clients.stream().filter(client -> client.id().equals(clientId)).findFirst().orElse(null);
    }
}
