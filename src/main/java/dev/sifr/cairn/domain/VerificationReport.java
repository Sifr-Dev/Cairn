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
        /** Chain recomputes and every link is intact. Says nothing about signer trust. */
        CHAIN_INTACT,
        /** At least one link does not recompute or the head/count is inconsistent. */
        CHAIN_BROKEN,
        /** The cairn has no attestations yet; there is nothing to link. */
        EMPTY
    }

    public VerificationReport {
        failures = List.copyOf(failures);
    }

    public boolean chainIntact() {
        return outcome == Outcome.CHAIN_INTACT;
    }
}
