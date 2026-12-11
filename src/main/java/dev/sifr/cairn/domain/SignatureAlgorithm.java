package dev.sifr.cairn.domain;

import java.util.regex.Pattern;

/**
 * Legacy v1 algorithm labels.
 *
 * <p>These strings remain parseable so old chains can be read and reported
 * honestly, but only the hybrid v2 suite ({@link SignatureSuite}) can produce a
 * trusted state. In particular, no RSA/ECDSA/PGP path is used for trust
 * decisions; this release deliberately does not replace post-quantum evidence
 * with a classical algorithm.
 */
public enum SignatureAlgorithm {
    ED25519,
    ECDSA_P256_SHA256,
    RSA_PSS_SHA256,
    MINISIGN,
    PGP;

    public static final Pattern WIRE_FORM =
            Pattern.compile("^(ed25519|ecdsa-p256-sha256|rsa-pss-sha256|minisign|pgp)$");

    public static SignatureAlgorithm fromWire(String wire) {
        return switch (wire) {
            case "ed25519" -> ED25519;
            case "ecdsa-p256-sha256" -> ECDSA_P256_SHA256;
            case "rsa-pss-sha256" -> RSA_PSS_SHA256;
            case "minisign" -> MINISIGN;
            case "pgp" -> PGP;
            default -> throw new IllegalArgumentException("unsupported signature algorithm: " + wire);
        };
    }

    public String wire() {
        return switch (this) {
            case ED25519 -> "ed25519";
            case ECDSA_P256_SHA256 -> "ecdsa-p256-sha256";
            case RSA_PSS_SHA256 -> "rsa-pss-sha256";
            case MINISIGN -> "minisign";
            case PGP -> "pgp";
        };
    }
}
