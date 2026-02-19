package dev.sifr.cairn.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;

/**
 * The canonical, domain-separated statements that hybrid signatures cover.
 *
 * <p>Every signature is made over a SHA-512 digest, never over an ad-hoc string:
 *
 * <pre>
 * digest = SHA-512( domain-tag || 0x00 || canonical-statement )
 * </pre>
 *
 * <p>The statement is canonical JSON (sorted keys, no insignificant whitespace,
 * exact stored predicate text). The domain tag keeps an attestation digest from
 * being replayed as a checkpoint or a key-registration statement. The digest is
 * encoded as {@code sha512:<base64url-without-padding>} inside the envelope so a
 * mismatch is reported before any public-key operation runs.
 *
 * <p>The chain itself remains {@code cairn-chain-v1} with SHA-256 entry hashes.
 * This is deliberate: existing chain hashes and offline verification keep working.
 * The signature layer is versioned separately and can move to a new chain version
 * later without pretending that an old chain already had the new format.
 */
public final class SignaturePayload {

    public static final String ATTESTATION_DOMAIN = "cairn-attestation-signature-v2";
    public static final String CHECKPOINT_DOMAIN = "cairn-checkpoint-signature-v2";
    public static final String KEY_REGISTRATION_DOMAIN = "cairn-key-registration-v2";
    public static final String HASH_ALGORITHM = "SHA-512";
    public static final int DIGEST_BYTES = 64;

    private static final Base64.Encoder BASE64URL = Base64.getUrlEncoder().withoutPadding();

    private SignaturePayload() {
    }

    /**
     * Statement signed for one attestation. The predicate is the exact canonical
     * JSON text that is stored and hashed by the chain; the SHA-256 of that text is
     * included again so a verifier cannot confuse two encodings of the same object.
     * Sequence is intentionally absent: the registry assigns it after the builder
     * signs, and including it would force a second signing round trip.
     */
    public static String attestationStatement(UUID cairnId, String builder, String kind,
                                              String canonicalPayload, String note) {
        Objects.requireNonNull(cairnId, "cairnId");
        Objects.requireNonNull(builder, "builder");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(canonicalPayload, "canonicalPayload");
        return "{\"builder\":" + CanonicalJson.quote(builder)
                + ",\"cairnId\":" + CanonicalJson.quote(cairnId.toString())
                + ",\"kind\":" + CanonicalJson.quote(kind)
                + ",\"note\":" + (note == null ? "null" : CanonicalJson.quote(note))
                + ",\"payload\":" + canonicalPayload
                + ",\"payloadSha256\":" + CanonicalJson.quote(ChainHasher.sha256Hex(canonicalPayload))
                + ",\"suite\":" + CanonicalJson.quote(SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire())
                + ",\"v\":2}";
    }

    public static byte[] attestationDigest(UUID cairnId, String builder, String kind,
                                           String canonicalPayload, String note) {
        return sha512DomainSeparated(ATTESTATION_DOMAIN,
                attestationStatement(cairnId, builder, kind, canonicalPayload, note));
    }

    public static String attestationDigestEncoded(UUID cairnId, String builder, String kind,
                                                  String canonicalPayload, String note) {
        return encodeDigest(attestationDigest(cairnId, builder, kind, canonicalPayload, note));
    }

    /** Statement signed for an external checkpoint over the current chain head. */
    public static String checkpointStatement(UUID cairnId, long checkpointSequence, String headHash,
                                             int attestationCount, String chainVersion) {
        Objects.requireNonNull(cairnId, "cairnId");
        Objects.requireNonNull(headHash, "headHash");
        Objects.requireNonNull(chainVersion, "chainVersion");
        return "{\"attestationCount\":" + attestationCount
                + ",\"cairnId\":" + CanonicalJson.quote(cairnId.toString())
                + ",\"chainVersion\":" + CanonicalJson.quote(chainVersion)
                + ",\"checkpointSequence\":" + checkpointSequence
                + ",\"headHash\":" + CanonicalJson.quote(headHash)
                + ",\"suite\":" + CanonicalJson.quote(SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire())
                + ",\"v\":2}";
    }

    public static byte[] checkpointDigest(UUID cairnId, long checkpointSequence, String headHash,
                                          int attestationCount, String chainVersion) {
        return sha512DomainSeparated(CHECKPOINT_DOMAIN,
                checkpointStatement(cairnId, checkpointSequence, headHash, attestationCount, chainVersion));
    }

    public static String checkpointDigestEncoded(UUID cairnId, long checkpointSequence, String headHash,
                                                 int attestationCount, String chainVersion) {
        return encodeDigest(checkpointDigest(cairnId, checkpointSequence, headHash, attestationCount, chainVersion));
    }

    /**
     * Statement signed when a public key is registered or rotated. It binds the
     * builder identity, key id, both public keys and the validity interval, so a
     * registration proof cannot be replayed for another builder or key.
     */
    public static String keyRegistrationStatement(UUID builderId, String builderName, String keyId,
                                                  String purpose, String ed25519PublicKey,
                                                  String mlDsaPublicKey, String notBefore,
                                                  String notAfter) {
        Objects.requireNonNull(builderId, "builderId");
        Objects.requireNonNull(builderName, "builderName");
        return "{\"builderId\":" + CanonicalJson.quote(builderId.toString())
                + ",\"builderName\":" + CanonicalJson.quote(builderName)
                + ",\"ed25519PublicKey\":" + CanonicalJson.quote(ed25519PublicKey)
                + ",\"keyId\":" + CanonicalJson.quote(keyId)
                + ",\"mlDsaPublicKey\":" + CanonicalJson.quote(mlDsaPublicKey)
                + ",\"notAfter\":" + (notAfter == null ? "null" : CanonicalJson.quote(notAfter))
                + ",\"notBefore\":" + CanonicalJson.quote(notBefore)
                + ",\"purpose\":" + CanonicalJson.quote(purpose)
                + ",\"suite\":" + CanonicalJson.quote(SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire())
                + ",\"v\":2}";
    }

    public static byte[] keyRegistrationDigest(UUID builderId, String builderName, String keyId,
                                               String purpose, String ed25519PublicKey,
                                               String mlDsaPublicKey, String notBefore, String notAfter) {
        return sha512DomainSeparated(KEY_REGISTRATION_DOMAIN,
                keyRegistrationStatement(builderId, builderName, keyId, purpose, ed25519PublicKey,
                        mlDsaPublicKey, notBefore, notAfter));
    }

    public static String keyRegistrationDigestEncoded(UUID builderId, String builderName, String keyId,
                                                      String purpose, String ed25519PublicKey,
                                                      String mlDsaPublicKey, String notBefore, String notAfter) {
        return encodeDigest(keyRegistrationDigest(builderId, builderName, keyId, purpose, ed25519PublicKey,
                mlDsaPublicKey, notBefore, notAfter));
    }

    public static byte[] sha512DomainSeparated(String domain, String statement) {
        Objects.requireNonNull(domain, "domain");
        Objects.requireNonNull(statement, "statement");
        try {
            MessageDigest digest = MessageDigest.getInstance(HASH_ALGORITHM);
            digest.update(domain.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            return digest.digest(statement.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-512 is required by the Java platform", e);
        }
    }

    public static String encodeDigest(byte[] digest) {
        if (digest.length != DIGEST_BYTES) {
            throw new IllegalArgumentException("expected a " + DIGEST_BYTES + "-byte SHA-512 digest");
        }
        return "sha512:" + BASE64URL.encodeToString(digest);
    }
}
