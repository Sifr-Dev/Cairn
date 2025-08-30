package dev.sifr.cairn.domain;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sifr.cairn.support.HybridTestKeys;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HybridSignatureVerifierTest {

    private static final UUID CAIRN = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final String PAYLOAD = "{\"artifact\":\"trusted\"}";

    private static VerificationKey key(HybridTestKeys keys, KeyStatus status) {
        return new VerificationKey(keys.keyId(), UUID.randomUUID(), "builder-1",
                SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire(), keys.ed25519PublicKey(),
                keys.mlDsaPublicKey(), status, KeyPurpose.BOTH,
                Instant.parse("2025-04-15T00:00:00Z"), null, null);
    }

    @Test
    void bothSignaturesVerify() throws org.bouncycastle.crypto.CryptoException {
        HybridTestKeys keys = HybridTestKeys.generate("key-1");
        byte[] digest = SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        SignatureEnvelope envelope = keys.attestationEnvelope(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        assertThat(HybridSignatureVerifier.verify(envelope, key(keys, KeyStatus.ACTIVE), digest).status())
                .isEqualTo(SignatureCheck.Status.VALID);
    }

    @Test
    void badPostQuantumSignatureIsDetected() throws org.bouncycastle.crypto.CryptoException {
        HybridTestKeys keys = HybridTestKeys.generate("key-1");
        byte[] digest = SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        SignatureEnvelope envelope = keys.attestationEnvelope(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        SignatureEnvelope tampered = SignatureEnvelope.hybrid(envelope.keyId(), envelope.payloadDigest(),
                HybridTestKeys.corrupt(envelope.mlDsa()), envelope.ed25519());
        assertThat(HybridSignatureVerifier.verify(tampered, key(keys, KeyStatus.ACTIVE), digest).status())
                .isEqualTo(SignatureCheck.Status.INVALID_ML_DSA);
    }

    @Test
    void badClassicalSignatureIsDetected() throws org.bouncycastle.crypto.CryptoException {
        HybridTestKeys keys = HybridTestKeys.generate("key-1");
        byte[] digest = SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        SignatureEnvelope envelope = keys.attestationEnvelope(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        SignatureEnvelope tampered = SignatureEnvelope.hybrid(envelope.keyId(), envelope.payloadDigest(),
                envelope.mlDsa(), HybridTestKeys.corrupt(envelope.ed25519()));
        assertThat(HybridSignatureVerifier.verify(tampered, key(keys, KeyStatus.ACTIVE), digest).status())
                .isEqualTo(SignatureCheck.Status.INVALID_ED25519);
    }

    @Test
    void bothBadSignaturesAreReportedTogether() throws org.bouncycastle.crypto.CryptoException {
        HybridTestKeys keys = HybridTestKeys.generate("key-1");
        byte[] digest = SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        SignatureEnvelope envelope = keys.attestationEnvelope(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        SignatureEnvelope tampered = SignatureEnvelope.hybrid(envelope.keyId(), envelope.payloadDigest(),
                HybridTestKeys.corrupt(envelope.mlDsa()), HybridTestKeys.corrupt(envelope.ed25519()));
        assertThat(HybridSignatureVerifier.verify(tampered, key(keys, KeyStatus.ACTIVE), digest).status())
                .isEqualTo(SignatureCheck.Status.INVALID_BOTH);
    }

    @Test
    void payloadDigestMismatchIsDetectedBeforeKeyOperations() throws org.bouncycastle.crypto.CryptoException {
        HybridTestKeys keys = HybridTestKeys.generate("key-1");
        byte[] other = SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", "{\"other\":1}", null);
        SignatureEnvelope envelope = keys.attestationEnvelope(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        assertThat(HybridSignatureVerifier.verify(envelope, key(keys, KeyStatus.ACTIVE), other).status())
                .isEqualTo(SignatureCheck.Status.PAYLOAD_DIGEST_MISMATCH);
    }

    @Test
    void unknownAndRevokedKeysAreReported() throws org.bouncycastle.crypto.CryptoException {
        HybridTestKeys keys = HybridTestKeys.generate("key-1");
        byte[] digest = SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        SignatureEnvelope envelope = keys.attestationEnvelope(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        assertThat(HybridSignatureVerifier.verify(envelope, null, digest).status())
                .isEqualTo(SignatureCheck.Status.UNKNOWN_KEY);
        assertThat(HybridSignatureVerifier.verify(envelope, key(keys, KeyStatus.REVOKED), digest).status())
                .isEqualTo(SignatureCheck.Status.REVOKED_KEY);
    }

    @Test
    void retiredKeyStillVerifiesHistoricalStatement() throws org.bouncycastle.crypto.CryptoException {
        HybridTestKeys keys = HybridTestKeys.generate("key-1");
        byte[] digest = SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        SignatureEnvelope envelope = keys.attestationEnvelope(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        assertThat(HybridSignatureVerifier.verify(envelope, key(keys, KeyStatus.RETIRED), digest).status())
                .isEqualTo(SignatureCheck.Status.VALID_RETIRED_KEY);
    }

    @Test
    void legacyEnvelopeIsNeverTrusted() throws org.bouncycastle.crypto.CryptoException {
        SignatureEnvelope legacy = SignatureEnvelope.legacy(new Signature("key-1", "ed25519", "c2ln"));
        assertThat(HybridSignatureVerifier.verify(legacy, key(HybridTestKeys.generate("key-1"), KeyStatus.ACTIVE),
                new byte[64]).status()).isEqualTo(SignatureCheck.Status.LEGACY_UNVERIFIED);
    }

    @Test
    void malformedAndOversizedMaterialIsRejected() throws org.bouncycastle.crypto.CryptoException {
        HybridTestKeys keys = HybridTestKeys.generate("key-1");
        byte[] digest = SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        SignatureEnvelope envelope = keys.attestationEnvelope(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        SignatureEnvelope shortSignature = SignatureEnvelope.hybrid(envelope.keyId(), envelope.payloadDigest(),
                Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[16]),
                envelope.ed25519());
        assertThat(HybridSignatureVerifier.verify(shortSignature, key(keys, KeyStatus.ACTIVE), digest).status())
                .isEqualTo(SignatureCheck.Status.MALFORMED);
    }

    @Test
    void registrationProofRequiresBothSignatures() throws org.bouncycastle.crypto.CryptoException {
        HybridTestKeys keys = HybridTestKeys.generate("key-1");
        UUID builderId = UUID.randomUUID();
        Instant notBefore = Instant.parse("2025-04-15T00:00:00Z");
        byte[] digest = SignaturePayload.keyRegistrationDigest(builderId, "builder-1", "key-1",
                "BOTH", keys.ed25519PublicKey(), keys.mlDsaPublicKey(), notBefore.toString(), null);
        HybridTestKeys.RegistrationProof proof = keys.registrationProof(builderId, "builder-1",
                KeyPurpose.BOTH, notBefore, null);
        assertThat(HybridSignatureVerifier.verifyRegistration(keys.mlDsaPublicKey(), keys.ed25519PublicKey(),
                digest, proof.mlDsaProof(), proof.ed25519Proof()).status()).isEqualTo(SignatureCheck.Status.VALID);
        assertThat(HybridSignatureVerifier.verifyRegistration(keys.mlDsaPublicKey(), keys.ed25519PublicKey(),
                digest, HybridTestKeys.corrupt(proof.mlDsaProof()), proof.ed25519Proof()).status())
                .isEqualTo(SignatureCheck.Status.INVALID_ML_DSA);
        assertThat(HybridSignatureVerifier.verifyRegistration(keys.mlDsaPublicKey(), keys.ed25519PublicKey(),
                digest, proof.mlDsaProof(), HybridTestKeys.corrupt(proof.ed25519Proof())).status())
                .isEqualTo(SignatureCheck.Status.INVALID_ED25519);
    }
}
