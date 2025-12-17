package dev.sifr.cairn.domain;

import java.util.List;

/** Signature and checkpoint trust result, independent of the chain-linkage result. */
public record TrustReport(
        SignatureState signatureState,
        TrustState trustState,
        CheckpointState checkpointState,
        int signedEntries,
        int legacyEntries,
        int unsignedEntries,
        List<AttestationTrust> attestations,
        List<SignatureFailure> failures,
        CheckpointVerification checkpoint) {

    public TrustReport {
        attestations = List.copyOf(attestations);
        failures = List.copyOf(failures);
    }
}
