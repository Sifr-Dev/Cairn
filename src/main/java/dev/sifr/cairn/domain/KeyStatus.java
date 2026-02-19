package dev.sifr.cairn.domain;

/**
 * Lifecycle of a registered builder key.
 *
 * <ul>
 *   <li>{@link #ACTIVE} — usable for new attestations and checkpoints.</li>
 *   <li>{@link #RETIRED} — replaced through rotation. Historical signatures made
 *       with it still verify, but new appends are rejected.</li>
 *   <li>{@link #REVOKED} — treated as compromised. Every statement carrying this
 *       key is untrusted, including statements recorded before the revocation.
 *       The registry never deletes the key, so the decision stays auditable.</li>
 * </ul>
 */
public enum KeyStatus {
    ACTIVE,
    RETIRED,
    REVOKED
}
