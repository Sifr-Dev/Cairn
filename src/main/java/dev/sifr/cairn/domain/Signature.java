package dev.sifr.cairn.domain;

import java.util.List;

/**
 * A legacy v1 signature envelope recorded by earlier releases.
 *
 * <p>{@code value} was never cryptographically verified. Rows containing this
 * envelope remain readable and chain-checkable, but {@link SignatureEnvelope}
 * reports them as {@code LEGACY_UNVERIFIED}; they can never produce a
 * {@code SIGNATURE_VERIFIED} result. New appends must use the hybrid v2 suite.
 */
public record Signature(String keyId, String algorithm, String value) {

    /**
     * Canonical JSON for a signature list. Written by hand so the exact bytes that
     * enter the chain do not depend on a JSON mapper's configuration.
     */
    public static String toCanonicalJson(List<Signature> signatures) {
        StringBuilder sb = new StringBuilder(64 + signatures.size() * 128);
        sb.append('[');
        for (int i = 0; i < signatures.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            Signature signature = signatures.get(i);
            sb.append('{')
                    .append("\"algorithm\":").append(CanonicalJson.quote(signature.algorithm()))
                    .append(",\"keyId\":").append(CanonicalJson.quote(signature.keyId()))
                    .append(",\"value\":").append(CanonicalJson.quote(signature.value()))
                    .append('}');
        }
        return sb.append(']').toString();
    }
}
