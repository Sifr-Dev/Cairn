package dev.sifr.cairn.domain;

/** Publication state of a cairn. */
public enum CairnStatus {
    /** Created, never verified. */
    UNVERIFIED,
    /** The last verification recomputed the chain successfully. */
    VERIFIED,
    /** The last verification found at least one broken link. */
    FAILED,
    /** Withdrawn by an administrator; no further attestations are accepted. */
    REVOKED
}
