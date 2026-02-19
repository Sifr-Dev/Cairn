package dev.sifr.cairn.api.dto;

import dev.sifr.cairn.domain.KeyPurpose;
import dev.sifr.cairn.domain.KeyStatus;
import dev.sifr.cairn.domain.SignatureSuite;
import dev.sifr.cairn.persistence.BuilderKey;
import java.time.Instant;
import java.util.UUID;

public record KeyResponse(
        UUID id,
        String keyId,
        UUID builderId,
        String builderName,
        SignatureSuite suite,
        KeyPurpose purpose,
        KeyStatus status,
        String ed25519PublicKey,
        String mlDsaPublicKey,
        Instant notBefore,
        Instant notAfter,
        Instant revokedAt,
        String revocationReason,
        String supersedesKeyId,
        String createdBy,
        Instant createdAt) {

    public static KeyResponse from(BuilderKey key) {
        return new KeyResponse(key.getId(), key.getKeyId(), key.getBuilder().getId(),
                key.getBuilder().getName(), SignatureSuite.fromWire(key.getSuite()).orElseThrow(),
                key.getPurpose(), key.getStatus(), key.getEd25519PublicKey(), key.getMlDsaPublicKey(),
                key.getNotBefore(), key.getNotAfter(), key.getRevokedAt(), key.getRevocationReason(),
                key.getSupersedesKeyId(), key.getCreatedBy(), key.getCreatedAt());
    }
}
