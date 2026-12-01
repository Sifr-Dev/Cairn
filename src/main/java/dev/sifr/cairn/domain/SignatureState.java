package dev.sifr.cairn.domain;

/** Aggregate signature state of a cairn. Deliberately separate from chain linkage. */
public enum SignatureState {
    /** No signature envelopes were recorded. */
    UNSIGNED,
    /** Only legacy v1 envelopes are present; they were never cryptographically checked. */
    LEGACY_UNVERIFIED,
    /** Some entries have verified hybrid signatures and some are legacy or unsigned. */
    SIGNATURE_PARTIAL,
    /** Every entry has at least one verified hybrid signature and no invalid envelope. */
    SIGNATURE_VERIFIED,
    /** At least one envelope failed verification, named an unknown/revoked key or was malformed. */
    SIGNATURE_INVALID
}
