package dev.sifr.cairn.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Security;
import java.util.HexFormat;
import org.bouncycastle.jcajce.interfaces.MLDSAPrivateKey;
import org.bouncycastle.jcajce.interfaces.MLDSAPublicKey;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cross-checks against published vectors and an independent implementation path.
 *
 * <p>The ML-DSA vector is a NIST ACVP-Server FIPS 204 sigVer case. The Ed25519
 * vector is RFC 8032 section 7.1 test 1. The JCA test uses the Bouncy Castle
 * provider's JCA facade against the lightweight API used by the application; it
 * is not an independent cryptographic implementation, but it does catch wrapper
 * and encoding mistakes. Honest scope: correctness of ML-DSA depends on the
 * library's FIPS 204 implementation and its evidence, not on this project's own
 * arithmetic (there is none).
 */
class HybridSignatureVectorsTest {

    private static final HexFormat HEX = HexFormat.of();

    private static final String RFC8032_PUBLIC_KEY =
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a";
    private static final String RFC8032_SIGNATURE =
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155"
                    + "5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b";

    @BeforeAll
    static void provider() {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    @Test
    void rfc8032Ed25519VectorVerifies() {
        assertThat(HybridSignatureVerifier.verifyEd25519(HEX.parseHex(RFC8032_PUBLIC_KEY), new byte[0],
                HEX.parseHex(RFC8032_SIGNATURE))).isTrue();
        byte[] tampered = HEX.parseHex(RFC8032_SIGNATURE);
        tampered[0] ^= 0x01;
        assertThat(HybridSignatureVerifier.verifyEd25519(HEX.parseHex(RFC8032_PUBLIC_KEY), new byte[0],
                tampered)).isFalse();
    }

    @Test
    void nistAcvpMlDsa65PositiveVectorVerifies() throws Exception {
        JsonNode vector = vector("vectors/mldsa65-sigver-positive.json");
        assertVectorShape(vector);
        assertThat(HybridSignatureVerifier.verifyMlDsa(
                HEX.parseHex(vector.get("pk").stringValue()),
                HEX.parseHex(vector.get("message").stringValue()),
                HEX.parseHex(vector.get("signature").stringValue()),
                HEX.parseHex(vector.get("context").stringValue()))).isTrue();
        // The same material must not verify under the empty context the registry
        // uses, which is why the ACVP context is part of the vector.
        assertThat(HybridSignatureVerifier.verifyMlDsa(
                HEX.parseHex(vector.get("pk").stringValue()),
                HEX.parseHex(vector.get("message").stringValue()),
                HEX.parseHex(vector.get("signature").stringValue()))).isFalse();
    }

    @Test
    void nistAcvpMlDsa65NegativeVectorIsRejected() throws Exception {
        JsonNode vector = vector("vectors/mldsa65-sigver-negative.json");
        assertThat(vector.get("testPassed").booleanValue()).isFalse();
        assertVectorShape(vector);
        assertThat(HybridSignatureVerifier.verifyMlDsa(
                HEX.parseHex(vector.get("pk").stringValue()),
                HEX.parseHex(vector.get("message").stringValue()),
                HEX.parseHex(vector.get("signature").stringValue()),
                HEX.parseHex(vector.get("context").stringValue()))).isFalse();
    }

    /**
     * The ACVP case is a pure, external, non-pre-hashed ML-DSA-65 verification
     * with a context string. Asserting the metadata keeps a future vector swap
     * from silently changing the signing mode under the same test name.
     */
    private static void assertVectorShape(JsonNode vector) {
        assertThat(vector.get("parameterSet").stringValue()).isEqualTo("ML-DSA-65");
        assertThat(vector.get("signatureInterface").stringValue()).isEqualTo("external");
        assertThat(vector.get("preHash").stringValue()).isEqualTo("pure");
        assertThat(vector.get("context").stringValue()).isNotEmpty();
        assertThat(HEX.parseHex(vector.get("pk").stringValue()))
                .hasSize(HybridSignatureVerifier.ML_DSA_65_PUBLIC_KEY_BYTES);
        assertThat(HEX.parseHex(vector.get("signature").stringValue()))
                .hasSize(HybridSignatureVerifier.ML_DSA_65_SIGNATURE_BYTES);
    }

    @Test
    void mlDsaSignaturesInteroperateWithTheJcaFacade() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("ML-DSA-65", "BC");
        KeyPair pair = generator.generateKeyPair();
        byte[] message = "cairn hybrid interop".getBytes(java.nio.charset.StandardCharsets.UTF_8);

        java.security.Signature jca = java.security.Signature.getInstance("ML-DSA-65", "BC");
        jca.initSign(pair.getPrivate());
        jca.update(message);
        byte[] jcaSignature = jca.sign();
        assertThat(HybridSignatureVerifier.verifyMlDsa(((MLDSAPublicKey) pair.getPublic()).getPublicData(),
                message, jcaSignature)).isTrue();

        org.bouncycastle.crypto.signers.MLDSASigner lightweight = new org.bouncycastle.crypto.signers.MLDSASigner();
        lightweight.init(true, new org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters(
                org.bouncycastle.crypto.params.MLDSAParameters.ml_dsa_65,
                ((MLDSAPrivateKey) pair.getPrivate()).getPrivateData()));
        lightweight.update(message, 0, message.length);
        byte[] lightweightSignature = lightweight.generateSignature();

        java.security.Signature verifier = java.security.Signature.getInstance("ML-DSA-65", "BC");
        verifier.initVerify(pair.getPublic());
        verifier.update(message);
        assertThat(verifier.verify(lightweightSignature)).isTrue();
    }

    private static JsonNode vector(String resource) throws Exception {
        try (InputStream input = HybridSignatureVectorsTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(input).as(resource).isNotNull();
            return JsonMapper.builder().build().readTree(input);
        }
    }
}
