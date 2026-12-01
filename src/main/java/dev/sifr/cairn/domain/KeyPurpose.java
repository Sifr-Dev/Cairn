package dev.sifr.cairn.domain;

/** What a registered key is allowed to sign. */
public enum KeyPurpose {
    ATTESTATION,
    CHECKPOINT,
    BOTH;

    public boolean canSignAttestations() {
        return this == ATTESTATION || this == BOTH;
    }

    public boolean canSignCheckpoints() {
        return this == CHECKPOINT || this == BOTH;
    }
}
