package dev.sifr.cairn.api.dto;

import dev.sifr.cairn.domain.KeyPurpose;
import dev.sifr.cairn.persistence.BuilderIdentity;
import java.time.Instant;
import java.util.UUID;

public record BuilderResponse(
        UUID id,
        String name,
        String displayName,
        String description,
        String createdBy,
        Instant createdAt) {

    public static BuilderResponse from(BuilderIdentity builder) {
        return new BuilderResponse(builder.getId(), builder.getName(), builder.getDisplayName(),
                builder.getDescription(), builder.getCreatedBy(), builder.getCreatedAt());
    }
}
