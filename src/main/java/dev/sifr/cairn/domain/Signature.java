package dev.sifr.cairn.domain;

import java.util.List;

/**
 * A recorded signature envelope.
 *
 * <p>{@code value} is the encoded signature bytes (hex or base64, decided by the
 * producer). The registry records and chains it; it does not verify it.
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
