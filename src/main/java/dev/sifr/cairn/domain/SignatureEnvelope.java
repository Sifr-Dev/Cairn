package dev.sifr.cairn.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * One signature attached to an attestation, a checkpoint or a key registration.
 *
 * <p>Version 2 is the hybrid statement: it carries an ML-DSA-65 signature, an
 * Ed25519 signature and the SHA-512 digest both cover. Version 1 is the legacy
 * envelope that earlier releases accepted without cryptographic verification; it
 * is parsed only so old chains stay readable and is never treated as trusted.
 *
 * <p>The parser is deliberately strict. Stored signature JSON is also part of the
 * hash chain, so accepting a non-canonical or ambiguous encoding here would make
 * the verifier's interpretation differ from the bytes that were hashed.
 */
public record SignatureEnvelope(
        int version,
        String keyId,
        String suite,
        String payloadDigest,
        String mlDsa,
        String ed25519,
        String algorithm,
        String value) {

    public static final int HYBRID_VERSION = 2;
    public static final int LEGACY_VERSION = 1;
    public static final int MAX_SIGNATURES = 16;

    private static final Pattern DIGEST = Pattern.compile("^sha512:[A-Za-z0-9_-]{86}$");
    private static final Set<String> HYBRID_FIELDS = Set.of(
            "v", "suite", "keyId", "payloadDigest", "mlDsa", "ed25519");
    private static final Set<String> LEGACY_FIELDS = Set.of("algorithm", "keyId", "value");

    private static final JsonMapper STRICT = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    public SignatureEnvelope {
        if (version == HYBRID_VERSION) {
            if (suite == null || payloadDigest == null || mlDsa == null || ed25519 == null
                    || algorithm != null || value != null) {
                throw new IllegalArgumentException("hybrid signature envelopes carry suite, digest and both signatures");
            }
            if (SignatureSuite.fromWire(suite).isEmpty()) {
                throw new IllegalArgumentException("unsupported signature suite: " + suite);
            }
            if (!DIGEST.matcher(payloadDigest).matches()) {
                throw new IllegalArgumentException("payloadDigest must be sha512: followed by 86 base64url characters");
            }
        } else if (version == LEGACY_VERSION) {
            if (algorithm == null || value == null || suite != null || payloadDigest != null
                    || mlDsa != null || ed25519 != null) {
                throw new IllegalArgumentException("legacy signature envelopes carry algorithm and value");
            }
            SignatureAlgorithm.fromWire(algorithm);
        } else {
            throw new IllegalArgumentException("unsupported signature envelope version: " + version);
        }
        if (keyId == null || keyId.isBlank()) {
            throw new IllegalArgumentException("keyId is required");
        }
    }

    public static SignatureEnvelope hybrid(String keyId, String payloadDigest, String mlDsa, String ed25519) {
        return new SignatureEnvelope(HYBRID_VERSION, keyId, SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire(),
                payloadDigest, mlDsa, ed25519, null, null);
    }

    public static SignatureEnvelope legacy(Signature signature) {
        return new SignatureEnvelope(LEGACY_VERSION, signature.keyId(), null, null, null, null,
                signature.algorithm(), signature.value());
    }

    public boolean isHybrid() {
        return version == HYBRID_VERSION;
    }

    public boolean isLegacy() {
        return version == LEGACY_VERSION;
    }

    /** Canonical JSON for this envelope. Keys are in ascending code-point order. */
    public String canonicalJson() {
        if (isHybrid()) {
            return "{\"ed25519\":" + CanonicalJson.quote(ed25519)
                    + ",\"keyId\":" + CanonicalJson.quote(keyId)
                    + ",\"mlDsa\":" + CanonicalJson.quote(mlDsa)
                    + ",\"payloadDigest\":" + CanonicalJson.quote(payloadDigest)
                    + ",\"suite\":" + CanonicalJson.quote(suite)
                    + ",\"v\":2}";
        }
        return "{\"algorithm\":" + CanonicalJson.quote(algorithm)
                + ",\"keyId\":" + CanonicalJson.quote(keyId)
                + ",\"value\":" + CanonicalJson.quote(value)
                + "}";
    }

    public static String toCanonicalJson(List<SignatureEnvelope> signatures) {
        StringBuilder out = new StringBuilder(64 + signatures.size() * 512);
        out.append('[');
        for (int i = 0; i < signatures.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(signatures.get(i).canonicalJson());
        }
        return out.append(']').toString();
    }

    /**
     * Strict parser for the value stored in {@code attestation.signatures_json}.
     * Unknown fields, duplicate keys, a missing hybrid component, an unknown
     * suite and an unsupported version are all rejected rather than ignored.
     */
    public static List<SignatureEnvelope> parse(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        JsonNode root;
        try {
            root = STRICT.readTree(json);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("signature JSON is not valid strict JSON", e);
        }
        if (!root.isArray()) {
            throw new IllegalArgumentException("signature JSON must be an array");
        }
        if (root.size() > MAX_SIGNATURES) {
            throw new IllegalArgumentException("at most " + MAX_SIGNATURES + " signatures are allowed");
        }
        List<SignatureEnvelope> signatures = new ArrayList<>(root.size());
        for (JsonNode node : root.values()) {
            signatures.add(parseOne(node));
        }
        return List.copyOf(signatures);
    }

    private static SignatureEnvelope parseOne(JsonNode node) {
        if (!node.isObject()) {
            throw new IllegalArgumentException("each signature must be a JSON object");
        }
        TreeSet<String> fields = new TreeSet<>();
        for (Map.Entry<String, JsonNode> member : node.properties()) {
            fields.add(member.getKey());
        }
        JsonNode version = node.get("v");
        if (version != null) {
            if (!version.isIntegralNumber() || version.intValue() != HYBRID_VERSION) {
                throw new IllegalArgumentException("unsupported signature envelope version");
            }
            requireExactFields(fields, HYBRID_FIELDS, "hybrid signature envelope");
            String suite = requiredText(node, "suite");
            String keyId = requiredText(node, "keyId");
            String payloadDigest = requiredText(node, "payloadDigest");
            String mlDsa = requiredText(node, "mlDsa");
            String ed25519 = requiredText(node, "ed25519");
            return hybrid(keyId, payloadDigest, mlDsa, ed25519).withSuite(suite);
        }
        requireExactFields(fields, LEGACY_FIELDS, "legacy signature envelope");
        return new SignatureEnvelope(LEGACY_VERSION,
                requiredText(node, "keyId"), null, null, null, null,
                requiredText(node, "algorithm"), requiredText(node, "value"));
    }

    private SignatureEnvelope withSuite(String declaredSuite) {
        SignatureSuite.fromWire(declaredSuite)
                .orElseThrow(() -> new IllegalArgumentException("unsupported signature suite: " + declaredSuite));
        if (!declaredSuite.equals(suite)) {
            throw new IllegalArgumentException("signature suite does not match the suite identifier");
        }
        return this;
    }

    private static void requireExactFields(Set<String> actual, Set<String> allowed, String label) {
        if (!actual.equals(allowed)) {
            Set<String> unexpected = new TreeSet<>(actual);
            unexpected.removeAll(allowed);
            Set<String> missing = new TreeSet<>(allowed);
            missing.removeAll(actual);
            throw new IllegalArgumentException(label + " has unexpected fields " + unexpected
                    + " or is missing " + missing);
        }
    }

    private static String requiredText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isString() || value.stringValue().isBlank()) {
            throw new IllegalArgumentException(field + " must be a non-empty string");
        }
        return value.stringValue();
    }
}
