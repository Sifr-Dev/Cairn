package dev.sifr.cairn.domain;

/** Result of checking one signature envelope, with a precise failure reason. */
public record SignatureCheck(Status status, String detail) {

    public enum Status {
        /** No signature envelope was supplied where trust policy requires one. */
        UNSIGNED,
        /** Both hybrid components verified against an active key. */
        VALID,
        /** Both components verified, but the key was retired through rotation. */
        VALID_RETIRED_KEY,
        /** ML-DSA-65 component did not verify. */
        INVALID_ML_DSA,
        /** Ed25519 component did not verify. */
        INVALID_ED25519,
        /** Both components failed. */
        INVALID_BOTH,
        /** Envelope, key or signature encoding is malformed. */
        MALFORMED,
        /** The envelope names an algorithm this build does not implement. */
        UNKNOWN_ALGORITHM,
        /** A hybrid envelope is missing one of its two required signatures. */
        STRIPPED_HYBRID,
        /** The signed payload digest is not the digest of the stored statement. */
        PAYLOAD_DIGEST_MISMATCH,
        /** No registered key has this key id. */
        UNKNOWN_KEY,
        /** The key exists but was revoked; no statement with it is trusted. */
        REVOKED_KEY,
        /** The key was retired by rotation and cannot sign new statements. */
        KEY_RETIRED,
        /** The key is outside its validity interval. */
        KEY_EXPIRED,
        /** The signature was made before the key's not-before time. */
        KEY_NOT_YET_VALID,
        /** The key belongs to a different builder than the attestation names. */
        BUILDER_MISMATCH,
        /** The key is registered for a different purpose (for example checkpoint-only). */
        WRONG_PURPOSE,
        /** A v1 envelope recorded by an older release. Never trusted. */
        LEGACY_UNVERIFIED
    }

    public static SignatureCheck of(Status status) {
        return new SignatureCheck(status, null);
    }

    public static SignatureCheck of(Status status, String detail) {
        return new SignatureCheck(status, detail);
    }

    public boolean valid() {
        return status == Status.VALID || status == Status.VALID_RETIRED_KEY;
    }

    public boolean legacy() {
        return status == Status.LEGACY_UNVERIFIED;
    }
}
