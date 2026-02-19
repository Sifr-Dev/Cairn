package dev.sifr.cairn.domain;

import java.util.Arrays;
import java.util.Base64;
import org.bouncycastle.crypto.CipherParameters;
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters;
import org.bouncycastle.crypto.params.MLDSAParameters;
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithContext;
import org.bouncycastle.crypto.signers.Ed25519Signer;
import org.bouncycastle.crypto.signers.MLDSASigner;

/**
 * FIPS 204 ML-DSA-65 plus RFC 8032 Ed25519 verification.
 *
 * <p>This class contains no cryptographic arithmetic. It calls the current
 * maintained Bouncy Castle lightweight API, validates lengths and encodings
 * before entry, and requires <em>both</em> signatures to verify for the hybrid
 * state. A missing ML-DSA signature is a {@link SignatureCheck.Status#STRIPPED_HYBRID},
 * not an Ed25519-only success.
 *
 * <p>Signing is intentionally not implemented here. The registry verifies
 * builder-produced statements and never stores private keys.
 */
public final class HybridSignatureVerifier {

    public static final int ML_DSA_65_PUBLIC_KEY_BYTES = 1952;
    public static final int ML_DSA_65_SIGNATURE_BYTES = 3309;
    public static final int ED25519_PUBLIC_KEY_BYTES = 32;
    public static final int ED25519_SIGNATURE_BYTES = 64;
    /** FIPS 204 limits the context string to 255 bytes. */
    public static final int ML_DSA_CONTEXT_MAX_BYTES = 255;

    private static final Base64.Decoder BASE64URL = Base64.getUrlDecoder();
    private static final Base64.Encoder BASE64URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final byte[] EMPTY_CONTEXT = new byte[0];

    private HybridSignatureVerifier() {
    }

    /** Verify a stored hybrid envelope against an expected domain-separated digest. */
    public static SignatureCheck verify(SignatureEnvelope envelope, VerificationKey key, byte[] expectedDigest) {
        if (envelope == null) {
            return SignatureCheck.of(SignatureCheck.Status.MALFORMED, "missing signature envelope");
        }
        if (envelope.isLegacy()) {
            return SignatureCheck.of(SignatureCheck.Status.LEGACY_UNVERIFIED,
                    "version 1 envelopes are recorded but never cryptographically trusted");
        }
        if (SignatureSuite.fromWire(envelope.suite()).isEmpty()) {
            return SignatureCheck.of(SignatureCheck.Status.UNKNOWN_ALGORITHM,
                    "unsupported signature suite: " + envelope.suite());
        }
        if (envelope.mlDsa() == null || envelope.mlDsa().isBlank()
                || envelope.ed25519() == null || envelope.ed25519().isBlank()) {
            return SignatureCheck.of(SignatureCheck.Status.STRIPPED_HYBRID,
                    "hybrid suite requires both ML-DSA-65 and Ed25519 signatures");
        }
        if (key == null) {
            return SignatureCheck.of(SignatureCheck.Status.UNKNOWN_KEY, "no registered key for " + envelope.keyId());
        }
        if (!SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire().equals(key.suite())) {
            return SignatureCheck.of(SignatureCheck.Status.UNKNOWN_ALGORITHM,
                    "registered key uses suite " + key.suite());
        }
        if (!envelope.payloadDigest().equals(SignaturePayload.encodeDigest(expectedDigest))) {
            return SignatureCheck.of(SignatureCheck.Status.PAYLOAD_DIGEST_MISMATCH,
                    "signed digest does not match the canonical statement");
        }
        if (key.status() == KeyStatus.REVOKED) {
            return SignatureCheck.of(SignatureCheck.Status.REVOKED_KEY,
                    "key " + key.keyId() + " was revoked");
        }

        byte[] mlDsa;
        byte[] ed25519;
        try {
            mlDsa = decodeBase64Url(envelope.mlDsa(), ML_DSA_65_SIGNATURE_BYTES, "ML-DSA signature");
            ed25519 = decodeBase64Url(envelope.ed25519(), ED25519_SIGNATURE_BYTES, "Ed25519 signature");
        } catch (IllegalArgumentException e) {
            return SignatureCheck.of(SignatureCheck.Status.MALFORMED, e.getMessage());
        }

        boolean mlDsaValid;
        boolean ed25519Valid;
        try {
            mlDsaValid = verifyMlDsa(decodeBase64Url(key.mlDsaPublicKey(), ML_DSA_65_PUBLIC_KEY_BYTES,
                    "ML-DSA public key"), expectedDigest, mlDsa);
            ed25519Valid = verifyEd25519(decodeBase64Url(key.ed25519PublicKey(), ED25519_PUBLIC_KEY_BYTES,
                    "Ed25519 public key"), expectedDigest, ed25519);
        } catch (IllegalArgumentException e) {
            return SignatureCheck.of(SignatureCheck.Status.MALFORMED, e.getMessage());
        } catch (RuntimeException e) {
            return SignatureCheck.of(SignatureCheck.Status.MALFORMED, "signature material could not be parsed");
        }

        SignatureCheck.Status status;
        if (mlDsaValid && ed25519Valid) {
            status = key.status() == KeyStatus.RETIRED
                    ? SignatureCheck.Status.VALID_RETIRED_KEY
                    : SignatureCheck.Status.VALID;
        } else if (!mlDsaValid && !ed25519Valid) {
            status = SignatureCheck.Status.INVALID_BOTH;
        } else if (!mlDsaValid) {
            status = SignatureCheck.Status.INVALID_ML_DSA;
        } else {
            status = SignatureCheck.Status.INVALID_ED25519;
        }
        return SignatureCheck.of(status);
    }

    /** Verify a key-registration proof. Both signatures over the registration digest are mandatory. */
    public static SignatureCheck verifyRegistration(String mlDsaPublicKey, String ed25519PublicKey,
                                                    byte[] expectedDigest, String mlDsaSignature,
                                                    String ed25519Signature) {
        return verifyRaw(mlDsaPublicKey, ed25519PublicKey, expectedDigest, mlDsaSignature, ed25519Signature);
    }

    /** Verify a checkpoint signature. Both signatures over the checkpoint digest are mandatory. */
    public static SignatureCheck verifyCheckpoint(VerificationKey key, byte[] expectedDigest,
                                                   String mlDsaSignature, String ed25519Signature) {
        if (key == null) {
            return SignatureCheck.of(SignatureCheck.Status.UNKNOWN_KEY);
        }
        if (key.status() == KeyStatus.REVOKED) {
            return SignatureCheck.of(SignatureCheck.Status.REVOKED_KEY);
        }
        if (!SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire().equals(key.suite())) {
            return SignatureCheck.of(SignatureCheck.Status.UNKNOWN_ALGORITHM);
        }
        SignatureCheck check = verifyRaw(key.mlDsaPublicKey(), key.ed25519PublicKey(), expectedDigest,
                mlDsaSignature, ed25519Signature);
        if (check.status() == SignatureCheck.Status.VALID && key.status() == KeyStatus.RETIRED) {
            return SignatureCheck.of(SignatureCheck.Status.VALID_RETIRED_KEY);
        }
        return check;
    }

    private static SignatureCheck verifyRaw(String mlDsaPublicKey, String ed25519PublicKey,
                                            byte[] expectedDigest, String mlDsaSignature, String ed25519Signature) {
        if (mlDsaSignature == null || mlDsaSignature.isBlank()
                || ed25519Signature == null || ed25519Signature.isBlank()) {
            return SignatureCheck.of(SignatureCheck.Status.STRIPPED_HYBRID,
                    "hybrid suite requires both ML-DSA-65 and Ed25519 signatures");
        }
        try {
            byte[] mlPub = decodeBase64Url(mlDsaPublicKey, ML_DSA_65_PUBLIC_KEY_BYTES, "ML-DSA public key");
            byte[] edPub = decodeBase64Url(ed25519PublicKey, ED25519_PUBLIC_KEY_BYTES, "Ed25519 public key");
            byte[] mlSig = decodeBase64Url(mlDsaSignature, ML_DSA_65_SIGNATURE_BYTES, "ML-DSA signature");
            byte[] edSig = decodeBase64Url(ed25519Signature, ED25519_SIGNATURE_BYTES, "Ed25519 signature");
            boolean mlOk = verifyMlDsa(mlPub, expectedDigest, mlSig);
            boolean edOk = verifyEd25519(edPub, expectedDigest, edSig);
            if (mlOk && edOk) {
                return SignatureCheck.of(SignatureCheck.Status.VALID);
            }
            if (!mlOk && !edOk) {
                return SignatureCheck.of(SignatureCheck.Status.INVALID_BOTH);
            }
            return SignatureCheck.of(mlOk ? SignatureCheck.Status.INVALID_ED25519
                    : SignatureCheck.Status.INVALID_ML_DSA);
        } catch (IllegalArgumentException e) {
            return SignatureCheck.of(SignatureCheck.Status.MALFORMED, e.getMessage());
        } catch (RuntimeException e) {
            return SignatureCheck.of(SignatureCheck.Status.MALFORMED, "signature material could not be parsed");
        }
    }

    /**
     * ML-DSA-65 verification over the supplied message bytes with an empty
     * context string, which is what the registry itself signs. Public for vector
     * tests.
     */
    public static boolean verifyMlDsa(byte[] publicKey, byte[] message, byte[] signature) {
        return verifyMlDsa(publicKey, message, signature, EMPTY_CONTEXT);
    }

    /**
     * ML-DSA-65 verification with an explicit FIPS 204 context string.
     *
     * <p>FIPS 204 builds the signed message representative as
     * {@code 0x00 || len(ctx) || ctx || M}, so a signature made with a non-empty
     * context only verifies when the same context is supplied. Cairn's own
     * statements are always signed with the empty context; this overload exists
     * because the published NIST ACVP sigVer vectors use non-empty contexts and
     * cannot be reproduced otherwise.
     */
    public static boolean verifyMlDsa(byte[] publicKey, byte[] message, byte[] signature, byte[] context) {
        if (context == null) {
            throw new IllegalArgumentException("an ML-DSA context is required; pass an empty array for none");
        }
        if (context.length > ML_DSA_CONTEXT_MAX_BYTES) {
            throw new IllegalArgumentException(
                    "ML-DSA context must be at most " + ML_DSA_CONTEXT_MAX_BYTES + " bytes");
        }
        MLDSAPublicKeyParameters key = new MLDSAPublicKeyParameters(MLDSAParameters.ml_dsa_65,
                Arrays.copyOf(publicKey, publicKey.length));
        CipherParameters parameters = context.length == 0 ? key : new ParametersWithContext(key, context);
        MLDSASigner verifier = new MLDSASigner();
        verifier.init(false, parameters);
        verifier.update(message, 0, message.length);
        return verifier.verifySignature(signature);
    }

    /** Ed25519 verification over the supplied message bytes. Public for RFC 8032 vector tests. */
    public static boolean verifyEd25519(byte[] publicKey, byte[] message, byte[] signature) {
        Ed25519PublicKeyParameters parameters = new Ed25519PublicKeyParameters(publicKey);
        Ed25519Signer verifier = new Ed25519Signer();
        verifier.init(false, parameters);
        verifier.update(message, 0, message.length);
        return verifier.verifySignature(signature);
    }

    /**
     * Strict base64url decoding without padding. Re-encoding must produce the
     * original text; this rejects padded, standard-base64 or whitespace-decorated
     * values that different decoders could interpret differently.
     */
    public static byte[] decodeBase64Url(String value, int expectedBytes, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " is missing");
        }
        byte[] decoded;
        try {
            decoded = BASE64URL.decode(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(label + " is not base64url");
        }
        if (!BASE64URL_ENCODER.encodeToString(decoded).equals(value)) {
            throw new IllegalArgumentException(label + " is not canonical unpadded base64url");
        }
        if (decoded.length != expectedBytes) {
            throw new IllegalArgumentException(label + " must be " + expectedBytes + " bytes");
        }
        return decoded;
    }

    public static String encodeBase64Url(byte[] value) {
        return BASE64URL_ENCODER.encodeToString(value);
    }
}
