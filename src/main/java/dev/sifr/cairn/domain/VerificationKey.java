package dev.sifr.cairn.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Public material from the key registry, in the form the domain verifier needs.
 * Keeping this a plain record means signature verification can be tested without
 * Spring or JPA.
 */
public record VerificationKey(
        String keyId,
        UUID builderId,
        String builderName,
        String suite,
        String ed25519PublicKey,
        String mlDsaPublicKey,
        KeyStatus status,
        KeyPurpose purpose,
        Instant notBefore,
        Instant notAfter,
        Instant revokedAt) {

    public boolean canSignAttestations() {
        return purpose != null && purpose.canSignAttestations();
    }

    public boolean canSignCheckpoints() {
        return purpose != null && purpose.canSignCheckpoints();
    }
}
