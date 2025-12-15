package dev.sifr.cairn.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class SignatureEnvelopeTest {

    private static final String DIGEST = "sha512:" + "A".repeat(86);

    @Test
    void hybridCanonicalJsonIsSortedAndVersioned() {
        SignatureEnvelope envelope = SignatureEnvelope.hybrid("key-1", DIGEST, "ml", "ed");
        assertThat(envelope.canonicalJson()).isEqualTo(
                "{\"ed25519\":\"ed\",\"keyId\":\"key-1\",\"mlDsa\":\"ml\","
                        + "\"payloadDigest\":\"" + DIGEST + "\","
                        + "\"suite\":\"hybrid-ml-dsa-65+ed25519\",\"v\":2}");
        assertThat(SignatureEnvelope.parse("[" + envelope.canonicalJson() + "]")).containsExactly(envelope);
    }

    @Test
    void legacyCanonicalJsonIsPreserved() {
        SignatureEnvelope legacy = SignatureEnvelope.legacy(new Signature("key-1", "ed25519", "c2ln"));
        assertThat(legacy.canonicalJson())
                .isEqualTo("{\"algorithm\":\"ed25519\",\"keyId\":\"key-1\",\"value\":\"c2ln\"}");
        assertThat(SignatureEnvelope.parse("[" + legacy.canonicalJson() + "]")).containsExactly(legacy);
    }

    @Test
    void signatureOrderIsSignificant() {
        SignatureEnvelope first = SignatureEnvelope.hybrid("a", DIGEST, "A", "B");
        SignatureEnvelope second = SignatureEnvelope.hybrid("b", DIGEST, "C", "D");
        assertThat(SignatureEnvelope.toCanonicalJson(List.of(first, second)))
                .isNotEqualTo(SignatureEnvelope.toCanonicalJson(List.of(second, first)));
    }

    @Test
    void duplicateKeysAreRejected() {
        String duplicate = "{\"algorithm\":\"ed25519\",\"algorithm\":\"pgp\",\"keyId\":\"k\",\"value\":\"v\"}";
        assertThatThrownBy(() -> SignatureEnvelope.parse(duplicate))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("strict JSON");
    }

    @Test
    void unknownFieldsAreRejected() {
        String extra = "{\"algorithm\":\"ed25519\",\"keyId\":\"k\",\"value\":\"v\",\"trusted\":true}";
        assertThatThrownBy(() -> SignatureEnvelope.parse("[" + extra + "]"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("unexpected fields");
    }

    @Test
    void missingHybridComponentIsRejected() {
        String stripped = "{\"keyId\":\"k\",\"mlDsa\":\"ml\",\"payloadDigest\":\"" + DIGEST
                + "\",\"suite\":\"hybrid-ml-dsa-65+ed25519\",\"v\":2}";
        assertThatThrownBy(() -> SignatureEnvelope.parse("[" + stripped + "]"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("missing");
    }

    @Test
    void unknownSuiteAndVersionAreRejected() {
        String unknownSuite = "{\"ed25519\":\"ed\",\"keyId\":\"k\",\"mlDsa\":\"ml\",\"payloadDigest\":\""
                + DIGEST + "\",\"suite\":\"rsa-pss-sha256\",\"v\":2}";
        assertThatThrownBy(() -> SignatureEnvelope.parse(unknownSuite))
                .isInstanceOf(IllegalArgumentException.class);

        String wrongVersion = "{\"ed25519\":\"ed\",\"keyId\":\"k\",\"mlDsa\":\"ml\",\"payloadDigest\":\""
                + DIGEST + "\",\"suite\":\"hybrid-ml-dsa-65+ed25519\",\"v\":1}";
        assertThatThrownBy(() -> SignatureEnvelope.parse(wrongVersion))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void trailingTokensAndTooManySignaturesAreRejected() {
        String envelope = SignatureEnvelope.hybrid("k", DIGEST, "ml", "ed").canonicalJson();
        assertThatThrownBy(() -> SignatureEnvelope.parse("[" + envelope + "] trailing"))
                .isInstanceOf(IllegalArgumentException.class);

        String many = "[" + String.join(",", java.util.Collections.nCopies(
                SignatureEnvelope.MAX_SIGNATURES + 1, envelope)) + "]";
        assertThatThrownBy(() -> SignatureEnvelope.parse(many))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at most");
    }
}
