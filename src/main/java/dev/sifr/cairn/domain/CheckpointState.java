package dev.sifr.cairn.domain;

/** Result of comparing the current head with the latest externally signed checkpoint. */
public enum CheckpointState {
    /** No checkpoint has ever been recorded and verification has not run. */
    NONE,
    /** No checkpoint exists for this cairn. */
    CHECKPOINT_MISSING,
    /** The latest checkpoint signature is valid and matches the current head and count. */
    CHECKPOINT_VERIFIED,
    /** A valid checkpoint names a different head or count than the chain currently has. */
    CHECKPOINT_MISMATCH,
    /** The checkpoint signature is invalid or its key is unusable. */
    CHECKPOINT_INVALID,
    /** The checkpoint references a key that is not registered. */
    CHECKPOINT_UNKNOWN_KEY,
    /** The checkpoint was signed by a revoked key. */
    CHECKPOINT_REVOKED_KEY
}
