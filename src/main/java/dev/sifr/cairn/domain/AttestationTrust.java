package dev.sifr.cairn.domain;

import java.util.List;

/** Per-entry signature outcome. */
public record AttestationTrust(
        long sequence,
        SignatureState state,
        int signatures,
        int validSignatures,
        List<SignatureFailure> failures) {

    public AttestationTrust {
        failures = List.copyOf(failures);
    }
}
