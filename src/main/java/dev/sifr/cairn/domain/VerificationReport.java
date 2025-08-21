package dev.sifr.cairn.domain;

import java.util.List;
import java.util.UUID;

/** Result of recomputing a cairn chain from stored bytes. */
public record VerificationReport(
        UUID cairnId,
        Outcome outcome,
        int entriesChecked,
        int unsignedEntries,
        String computedHeadHash,
        String recordedHeadHash,
        List<ChainFailure> failures) {

    public enum Outcome {
        /** Chain recomputes and every link is intact. */
        VALID,
        /** At least one link does not recompute. */
        INVALID,
        /** The cairn has no attestations yet; there is nothing to link. */
        EMPTY
    }

    public VerificationReport {
        failures = List.copyOf(failures);
    }
}
