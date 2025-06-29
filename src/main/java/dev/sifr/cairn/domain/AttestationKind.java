package dev.sifr.cairn.domain;

/** Kind of evidence attached to a cairn. */
public enum AttestationKind {
    /** Provenance describing how the artifact was produced. */
    BUILD,
    /** Software bill of materials for the artifact. */
    SBOM,
    /** Test or scan result for the artifact. */
    TEST,
    /** Independent verification statement. */
    VERIFICATION,
    /** Human or automated signature over the artifact or its provenance. */
    SIGNATURE,
    /** Any other evidence; consumers should not interpret the payload. */
    OTHER
}
