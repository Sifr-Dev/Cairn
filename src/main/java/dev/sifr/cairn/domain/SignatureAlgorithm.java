package dev.sifr.cairn.domain;

import java.util.regex.Pattern;

/**
 * Signature syntax accepted by the registry.
 *
 * <p>Only the envelope is validated. Cryptographic verification against a key
 * registry is not implemented; see {@code docs/THREAT-MODEL.md}.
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
