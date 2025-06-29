package dev.sifr.cairn.domain;

/** A single, located integrity defect in a chain. */
public record ChainFailure(long sequence, FailureCode code, String detail) {

    public enum FailureCode {
        GENESIS_MISMATCH,
        SEQUENCE_GAP,
        PREV_HASH_MISMATCH,
        PAYLOAD_DIGEST_MISMATCH,
        ENTRY_HASH_MISMATCH,
        HEAD_MISMATCH,
        COUNT_MISMATCH
    }
}
