package dev.sifr.cairn.domain;

/**
 * Overall trust decision. {@link #CHAIN_ONLY} is not a failure: it means the
 * registry can prove the bytes were not changed relative to what it stored, but
 * cannot prove who produced them or that the current head is the head an external
 * party saw earlier.
 */
public enum TrustState {
    /** Nothing has been verified yet, or the chain is empty. */
    UNVERIFIED,
    /** Chain linkage is intact, but signatures and/or an external checkpoint are missing. */
    CHAIN_ONLY,
    /** Linkage, every hybrid signature and the latest external checkpoint verified. */
    TRUSTED,
    /** Linkage is broken, a signature is invalid/revoked, or the head contradicts a signed checkpoint. */
    DISTRUSTED
}
