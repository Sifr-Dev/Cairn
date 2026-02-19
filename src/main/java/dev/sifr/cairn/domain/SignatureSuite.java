package dev.sifr.cairn.domain;

import java.util.Optional;

/**
 * Versioned, algorithm-agile signature suites understood by the registry.
 *
 * <p>The only suite that can create a <em>trusted</em> statement is
 * {@link #HYBRID_ML_DSA_65_ED25519}: a FIPS 204 ML-DSA-65 signature and an
 * RFC 8032 Ed25519 signature over the same domain-separated SHA-512 digest.
 * Both components must verify. The suite identifier is part of every signature
 * envelope, so an attacker cannot silently downgrade a hybrid statement to a
 * single classical signature: the verifier rejects a missing component instead
 * of treating it as an Ed25519-only statement.
 *
 * <p>Legacy v1 envelopes are still parsed for old rows (see
 * {@link SignatureEnvelope}), but they never produce a
 * {@code SIGNATURE_VERIFIED} result.
 */
public enum SignatureSuite {

    HYBRID_ML_DSA_65_ED25519("hybrid-ml-dsa-65+ed25519", 2, "ML-DSA-65", "Ed25519");

    private final String wire;
    private final int version;
    private final String pqAlgorithm;
    private final String classicalAlgorithm;

    SignatureSuite(String wire, int version, String pqAlgorithm, String classicalAlgorithm) {
        this.wire = wire;
        this.version = version;
        this.pqAlgorithm = pqAlgorithm;
        this.classicalAlgorithm = classicalAlgorithm;
    }

    public String wire() {
        return wire;
    }

    public int version() {
        return version;
    }

    public String pqAlgorithm() {
        return pqAlgorithm;
    }

    public String classicalAlgorithm() {
        return classicalAlgorithm;
    }

    /** Exact, case-sensitive lookup. Unknown suites are not silently mapped. */
    public static Optional<SignatureSuite> fromWire(String wire) {
        if (wire == null) {
            return Optional.empty();
        }
        for (SignatureSuite suite : values()) {
            if (suite.wire.equals(wire)) {
                return Optional.of(suite);
            }
        }
        return Optional.empty();
    }
}
