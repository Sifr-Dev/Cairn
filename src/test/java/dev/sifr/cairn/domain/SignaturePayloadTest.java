package dev.sifr.cairn.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SignaturePayloadTest {

    private static final UUID CAIRN = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID BUILDER = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final String PAYLOAD = "{\"a\":1,\"b\":\"café\"}";

    @Test
    void attestationStatementIsCanonicalAndBindsEveryField() {
        String statement = SignaturePayload.attestationStatement(CAIRN, "builder-1", "BUILD", PAYLOAD, "note");
        assertThat(statement).isEqualTo("{\"builder\":\"builder-1\","
                + "\"cairnId\":\"11111111-2222-3333-4444-555555555555\","
                + "\"kind\":\"BUILD\",\"note\":\"note\",\"payload\":{\"a\":1,\"b\":\"café\"},"
                + "\"payloadSha256\":\"" + ChainHasher.sha256Hex(PAYLOAD) + "\","
                + "\"suite\":\"hybrid-ml-dsa-65+ed25519\",\"v\":2}");

        assertThat(SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, "note"))
                .isNotEqualTo(SignaturePayload.attestationDigest(CAIRN, "builder-2", "BUILD", PAYLOAD, "note"));
        assertThat(SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, "note"))
                .isNotEqualTo(SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, null));
        assertThat(SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, "note"))
                .isNotEqualTo(SignaturePayload.attestationDigest(CAIRN, "builder-1", "SBOM", PAYLOAD, "note"));
    }

    @Test
    void domainsAreSeparated() {
        byte[] attestation = SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        byte[] checkpoint = SignaturePayload.checkpointDigest(CAIRN, 1, "f".repeat(64), 1, "cairn-chain-v1");
        byte[] registration = SignaturePayload.keyRegistrationDigest(BUILDER, "builder-1", "key-1",
                "BOTH", "ed", "ml", "2026-01-01T00:00:00Z", null);
        assertThat(attestation).hasSize(64).isNotEqualTo(checkpoint).isNotEqualTo(registration);
        assertThat(SignaturePayload.encodeDigest(attestation))
                .startsWith("sha512:")
                .hasSize(7 + 86);
    }

    @Test
    void digestIsDomainSeparatedSha512() throws Exception {
        String statement = SignaturePayload.attestationStatement(CAIRN, "builder-1", "BUILD", PAYLOAD, null);
        MessageDigest digest = MessageDigest.getInstance("SHA-512");
        digest.update(SignaturePayload.ATTESTATION_DOMAIN.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
        byte[] expected = digest.digest(statement.getBytes(StandardCharsets.UTF_8));
        assertThat(SignaturePayload.attestationDigest(CAIRN, "builder-1", "BUILD", PAYLOAD, null))
                .isEqualTo(expected);
    }

    @Test
    void checkpointStatementBindsSequenceHeadAndCount() {
        String statement = SignaturePayload.checkpointStatement(CAIRN, 3, "a".repeat(64), 7, "cairn-chain-v1");
        assertThat(statement).contains("\"checkpointSequence\":3")
                .contains("\"headHash\":\"" + "a".repeat(64) + "\"")
                .contains("\"attestationCount\":7");
    }
}
