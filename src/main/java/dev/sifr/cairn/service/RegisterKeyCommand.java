package dev.sifr.cairn.service;

import dev.sifr.cairn.domain.KeyPurpose;
import dev.sifr.cairn.domain.SignatureSuite;
import java.time.Instant;

/**
 * A key registration or rotation proof. Both public keys and both signatures are
 * mandatory; the server verifies the proof of possession before storing anything.
 */
public record RegisterKeyCommand(
        String keyId,
        SignatureSuite suite,
        KeyPurpose purpose,
        String ed25519PublicKey,
        String mlDsaPublicKey,
        Instant notBefore,
        Instant notAfter,
        String mlDsaProof,
        String ed25519Proof) {
}
