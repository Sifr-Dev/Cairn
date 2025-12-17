package dev.sifr.cairn.support;

import dev.sifr.cairn.domain.HybridSignatureVerifier;
import dev.sifr.cairn.domain.KeyPurpose;
import dev.sifr.cairn.domain.SignatureEnvelope;
import dev.sifr.cairn.domain.SignaturePayload;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator;
import org.bouncycastle.crypto.generators.MLDSAKeyPairGenerator;
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters;
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters;
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters;
import org.bouncycastle.crypto.params.MLDSAKeyGenerationParameters;
import org.bouncycastle.crypto.params.MLDSAParameters;
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters;
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters;
import org.bouncycastle.crypto.signers.Ed25519Signer;
import org.bouncycastle.crypto.signers.MLDSASigner;

/** Test-only key generation and signing. No private key handling exists in production. */
public final class HybridTestKeys {

    private final String keyId;
    private final MLDSAPrivateKeyParameters mlDsaPrivate;
    private final MLDSAPublicKeyParameters mlDsaPublic;
    private final Ed25519PrivateKeyParameters ed25519Private;
    private final Ed25519PublicKeyParameters ed25519Public;

    private HybridTestKeys(String keyId, MLDSAPrivateKeyParameters mlDsaPrivate,
                           MLDSAPublicKeyParameters mlDsaPublic,
                           Ed25519PrivateKeyParameters ed25519Private,
                           Ed25519PublicKeyParameters ed25519Public) {
        this.keyId = keyId;
        this.mlDsaPrivate = mlDsaPrivate;
        this.mlDsaPublic = mlDsaPublic;
        this.ed25519Private = ed25519Private;
        this.ed25519Public = ed25519Public;
    }

    public static HybridTestKeys generate(String keyId) {
        SecureRandom random = new SecureRandom();
        MLDSAKeyPairGenerator mlGenerator = new MLDSAKeyPairGenerator();
        mlGenerator.init(new MLDSAKeyGenerationParameters(random, MLDSAParameters.ml_dsa_65));
        AsymmetricCipherKeyPair mlPair = mlGenerator.generateKeyPair();
        Ed25519KeyPairGenerator edGenerator = new Ed25519KeyPairGenerator();
        edGenerator.init(new Ed25519KeyGenerationParameters(random));
        AsymmetricCipherKeyPair edPair = edGenerator.generateKeyPair();
        return new HybridTestKeys(keyId, (MLDSAPrivateKeyParameters) mlPair.getPrivate(),
                (MLDSAPublicKeyParameters) mlPair.getPublic(),
                (Ed25519PrivateKeyParameters) edPair.getPrivate(),
                (Ed25519PublicKeyParameters) edPair.getPublic());
    }

    public String keyId() {
        return keyId;
    }

    public String mlDsaPublicKey() {
        return HybridSignatureVerifier.encodeBase64Url(mlDsaPublic.getEncoded());
    }

    public String ed25519PublicKey() {
        return HybridSignatureVerifier.encodeBase64Url(ed25519Public.getEncoded());
    }

    public HybridSignature sign(byte[] message) throws org.bouncycastle.crypto.CryptoException {
        MLDSASigner mlSigner = new MLDSASigner();
        mlSigner.init(true, mlDsaPrivate);
        mlSigner.update(message, 0, message.length);
        byte[] mlSignature = mlSigner.generateSignature();
        Ed25519Signer edSigner = new Ed25519Signer();
        edSigner.init(true, ed25519Private);
        edSigner.update(message, 0, message.length);
        byte[] edSignature = edSigner.generateSignature();
        return new HybridSignature(HybridSignatureVerifier.encodeBase64Url(mlSignature),
                HybridSignatureVerifier.encodeBase64Url(edSignature));
    }

    public RegistrationProof registrationProof(UUID builderId, String builderName, KeyPurpose purpose,
                                                Instant notBefore, Instant notAfter) throws org.bouncycastle.crypto.CryptoException {
        byte[] digest = SignaturePayload.keyRegistrationDigest(builderId, builderName, keyId,
                purpose.name(), ed25519PublicKey(), mlDsaPublicKey(), notBefore.toString(),
                notAfter == null ? null : notAfter.toString());
        HybridSignature signature = sign(digest);
        return new RegistrationProof(signature.mlDsa(), signature.ed25519());
    }

    public SignatureEnvelope attestationEnvelope(UUID cairnId, String builder, String kind,
                                                 String canonicalPayload, String note) throws org.bouncycastle.crypto.CryptoException {
        byte[] digest = SignaturePayload.attestationDigest(cairnId, builder, kind, canonicalPayload, note);
        HybridSignature signature = sign(digest);
        return SignatureEnvelope.hybrid(keyId, SignaturePayload.encodeDigest(digest),
                signature.mlDsa(), signature.ed25519());
    }

    public CheckpointSignature checkpoint(UUID cairnId, long sequence, String headHash, int count) throws org.bouncycastle.crypto.CryptoException {
        byte[] digest = SignaturePayload.checkpointDigest(cairnId, sequence, headHash, count,
                dev.sifr.cairn.domain.ChainHasher.CHAIN_VERSION);
        HybridSignature signature = sign(digest);
        return new CheckpointSignature(signature.mlDsa(), signature.ed25519());
    }

    /** Corrupt one byte of a base64url signature without changing its length. */
    public static String corrupt(String base64url) {
        byte[] bytes = Base64.getUrlDecoder().decode(base64url);
        bytes[bytes.length / 2] ^= 0x01;
        return HybridSignatureVerifier.encodeBase64Url(bytes);
    }

    public record HybridSignature(String mlDsa, String ed25519) {
    }

    public record RegistrationProof(String mlDsaProof, String ed25519Proof) {
    }

    public record CheckpointSignature(String mlDsa, String ed25519) {
    }
}
