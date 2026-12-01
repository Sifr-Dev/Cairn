package dev.sifr.cairn.domain;

/**
 * Publication state of a cairn.
 *
 * <p>The old {@code VERIFIED} value was ambiguous: it meant the hash chain
 * recomputed, not that a trusted builder had signed anything. It is replaced by
 * {@link #CHAIN_INTACT} (linkage only) and {@link #TRUSTED} (linkage, verified
 * hybrid signatures and a verified external checkpoint). The Flyway V2 migration
 * rewrites existing {@code VERIFIED} rows to {@code CHAIN_INTACT}; this is a
 * deliberate, documented semantic migration, not a silent reinterpretation.
 */
public enum CairnStatus {
    /** Created, never verified. */
    UNVERIFIED,
    /** The last verification recomputed every link; signatures may be absent or legacy. */
    CHAIN_INTACT,
    /** Linkage, all hybrid signatures and the latest external checkpoint verified. */
    TRUSTED,
    /** The last verification found a broken link, a bad signature or a checkpoint mismatch. */
    FAILED,
    /** Withdrawn by an administrator; no further attestations are accepted. */
    REVOKED
}
