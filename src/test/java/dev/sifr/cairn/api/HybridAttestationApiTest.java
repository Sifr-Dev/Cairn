package dev.sifr.cairn.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.sifr.cairn.domain.CanonicalJson;
import dev.sifr.cairn.domain.ChainHasher;
import dev.sifr.cairn.domain.SignatureEnvelope;
import dev.sifr.cairn.support.HybridTestKeys;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/**
 * Strict-mode API behaviour: only hybrid ML-DSA-65 + Ed25519 statements are
 * accepted, rotational/revocation semantics are enforced, and a stored signature
 * tamper is distinguished from a chain tamper.
 */
@TestPropertySource(properties = "cairn.trust.mode=STRICT")
class HybridAttestationApiTest extends AbstractApiTest {

    /** The note is part of the signed statement, so signer and request must agree on it. */
    private static final String SIGNED_NOTE = "built in CI";

    @Test
    void signedAppendIsSignatureVerifiedButNotTrustedWithoutCheckpoint() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/signed@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("signed-builder");

        appendSigned(cairn, "\"v0\"", "{\"step\":1}", builder).andExpect(status().isCreated());

        mvc.perform(post("/api/v1/cairns/{id}/verify", cairn).with(as("ATTESTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chainState").value("CHAIN_INTACT"))
                .andExpect(jsonPath("$.outcome").value("CHAIN_INTACT"))
                .andExpect(jsonPath("$.signatureState").value("SIGNATURE_VERIFIED"))
                .andExpect(jsonPath("$.signatureVerifiedEntries").value(1))
                .andExpect(jsonPath("$.trustState").value("CHAIN_ONLY"))
                .andExpect(jsonPath("$.checkpointState").value("CHECKPOINT_MISSING"))
                .andExpect(jsonPath("$.status").value("CHAIN_INTACT"));

        mvc.perform(get("/api/v1/cairns/{id}/attestations/{sequence}", cairn, 1).with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signatureState").value("SIGNATURE_VERIFIED"));
    }

    @Test
    void unsignedAndLegacyAppendsAreRejectedInStrictMode() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/strict@1.0.0", DIGEST_A);

        mvc.perform(post("/api/v1/cairns/{id}/attestations", cairn)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.IF_MATCH, "\"v0\"")
                        .content("{\"kind\":\"BUILD\",\"builder\":\"b\",\"predicate\":{\"a\":1}}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/invalid-signature"))
                .andExpect(jsonPath("$.signatureStatus").value("UNSIGNED"));

        mvc.perform(post("/api/v1/cairns/{id}/attestations", cairn)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.IF_MATCH, "\"v0\"")
                        .content("""
                                {"kind":"BUILD","builder":"b","predicate":{"a":1},
                                 "signatures":[{"keyId":"key-1","algorithm":"ed25519","value":"c2ln"}]}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.signatureStatus").value("LEGACY_UNVERIFIED"));
    }

    @Test
    void badPostQuantumAndClassicalSignaturesAreRejected() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/bad@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("bad-builder");
        SignatureEnvelope good = envelope(cairn, builder, "{\"a\":1}");

        postEnvelope(cairn, "\"v0\"", builder.name(), good.keyId(), good.payloadDigest(),
                HybridTestKeys.corrupt(good.mlDsa()), good.ed25519())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.signatureStatus").value("INVALID_ML_DSA"));

        postEnvelope(cairn, "\"v0\"", builder.name(), good.keyId(), good.payloadDigest(),
                good.mlDsa(), HybridTestKeys.corrupt(good.ed25519()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.signatureStatus").value("INVALID_ED25519"));
    }

    @Test
    void unknownAndRevokedKeysAreRejected() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/keys@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("key-builder");
        SignatureEnvelope good = envelope(cairn, builder, "{\"a\":1}");

        postEnvelope(cairn, "\"v0\"", builder.name(), "missing-key", good.payloadDigest(),
                good.mlDsa(), good.ed25519())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.signatureStatus").value("UNKNOWN_KEY"));

        mvc.perform(post("/api/v1/builders/{id}/keys/{keyId}/revoke", builder.id(), builder.keys().keyId())
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"laptop stolen\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"));

        postEnvelope(cairn, "\"v0\"", builder.name(), good.keyId(), good.payloadDigest(),
                good.mlDsa(), good.ed25519())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.signatureStatus").value("REVOKED_KEY"));
    }

    @Test
    void rotationRetiresOldKeyWhileHistoricalSignaturesStayValid() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/rotate@1.0.0", DIGEST_A);
        TestBuilder first = registerBuilder("rotate-builder");
        appendSigned(cairn, "\"v0\"", "{\"a\":1}", first).andExpect(status().isCreated());

        HybridTestKeys replacement = HybridTestKeys.generate("rotate-key-2");
        Instant notBefore = Instant.parse("2026-01-02T00:00:00Z");
        HybridTestKeys.RegistrationProof proof = replacement.registrationProof(first.id(), first.name(),
                dev.sifr.cairn.domain.KeyPurpose.BOTH, notBefore, null);

        mvc.perform(post("/api/v1/builders/{id}/keys/{keyId}/rotate", first.id(), first.keys().keyId())
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"keyId":"%s","suite":"hybrid-ml-dsa-65+ed25519","purpose":"BOTH",
                                 "ed25519PublicKey":"%s","mlDsaPublicKey":"%s","notBefore":"%s",
                                 "mlDsaProof":"%s","ed25519Proof":"%s"}
                                """.formatted(replacement.keyId(), replacement.ed25519PublicKey(),
                                replacement.mlDsaPublicKey(), notBefore, proof.mlDsaProof(),
                                proof.ed25519Proof())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.replacement.status").value("ACTIVE"))
                .andExpect(jsonPath("$.retired.status").value("RETIRED"));

        // The old key can no longer sign new statements.
        appendSigned(cairn, "\"v1\"", "{\"a\":1}", first)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.signatureStatus").value("KEY_RETIRED"));

        TestBuilder second = new TestBuilder(first.id(), first.name(), replacement);
        appendSigned(cairn, "\"v1\"", "{\"a\":1}", second).andExpect(status().isCreated());

        mvc.perform(post("/api/v1/cairns/{id}/verify", cairn).with(as("ATTESTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signatureState").value("SIGNATURE_VERIFIED"))
                .andExpect(jsonPath("$.signatureVerifiedEntries").value(2));
    }

    @Test
    void strippedHybridAndUnknownSuiteAreRejected() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/stripped@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("strip-builder");
        SignatureEnvelope good = envelope(cairn, builder, "{\"a\":1}");

        mvc.perform(post("/api/v1/cairns/{id}/attestations", cairn)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.IF_MATCH, "\"v0\"")
                        .content("""
                                {"kind":"BUILD","builder":"%s","predicate":{"a":1},
                                 "signatures":[{"keyId":"%s","version":2,
                                 "suite":"hybrid-ml-dsa-65+ed25519","payloadDigest":"%s","mlDsa":"%s"}]}
                                """.formatted(builder.name(), good.keyId(), good.payloadDigest(), good.mlDsa())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/invalid-signature"))
                .andExpect(jsonPath("$.signatureStatus").value("STRIPPED_HYBRID"));

        mvc.perform(post("/api/v1/cairns/{id}/attestations", cairn)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.IF_MATCH, "\"v0\"")
                        .content("""
                                {"kind":"BUILD","builder":"%s","predicate":{"a":1},
                                 "signatures":[{"keyId":"%s","version":2,
                                 "suite":"ml-dsa-65","payloadDigest":"%s","mlDsa":"%s","ed25519":"%s"}]}
                                """.formatted(builder.name(), good.keyId(), good.payloadDigest(),
                                good.mlDsa(), good.ed25519())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/invalid-signature"))
                .andExpect(jsonPath("$.signatureStatus").value("UNKNOWN_ALGORITHM"));
    }

    @Test
    void storedSignatureTamperIsChainIntactButSignatureInvalid() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/sigtamper@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("tamper-builder");
        appendSigned(cairn, "\"v0\"", "{\"artifact\":\"trusted\"}", builder).andExpect(status().isCreated());

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT seq_no, payload_digest, signatures_json, note, prev_hash FROM attestation WHERE cairn_id = ?",
                UUID.fromString(cairn));
        String signaturesJson = (String) row.get("signatures_json");
        SignatureEnvelope envelope = SignatureEnvelope.parse(signaturesJson).getFirst();
        String tampered = SignatureEnvelope.toCanonicalJson(java.util.List.of(
                SignatureEnvelope.hybrid(envelope.keyId(), envelope.payloadDigest(),
                        envelope.mlDsa(), HybridTestKeys.corrupt(envelope.ed25519()))));
        long sequence = ((Number) row.get("seq_no")).longValue();
        String newEntryHash = ChainHasher.entryHash(cairn, sequence, "BUILD", builder.name(),
                (String) row.get("payload_digest"), tampered, (String) row.get("note"),
                (String) row.get("prev_hash"));
        jdbc.update("UPDATE attestation SET signatures_json = ?, entry_hash = ? WHERE cairn_id = ?",
                tampered, newEntryHash, UUID.fromString(cairn));
        jdbc.update("UPDATE cairn SET head_hash = ? WHERE id = ?", newEntryHash, UUID.fromString(cairn));

        mvc.perform(post("/api/v1/cairns/{id}/verify", cairn).with(as("ATTESTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chainState").value("CHAIN_INTACT"))
                .andExpect(jsonPath("$.signatureState").value("SIGNATURE_INVALID"))
                .andExpect(jsonPath("$.trustState").value("DISTRUSTED"))
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.signatureFailures[*].status",
                        Matchers.hasItem("INVALID_ED25519")));
    }

    @Test
    void revocationOfASigningKeyDistrustsExistingEvidence() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/revoked@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("revoked-builder");
        appendSigned(cairn, "\"v0\"", "{\"artifact\":\"trusted\"}", builder).andExpect(status().isCreated());

        mvc.perform(post("/api/v1/cairns/{id}/verify", cairn).with(as("ATTESTOR")))
                .andExpect(jsonPath("$.signatureState").value("SIGNATURE_VERIFIED"));

        mvc.perform(post("/api/v1/builders/{id}/keys/{keyId}/revoke", builder.id(), builder.keys().keyId())
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"key compromise\"}"))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/cairns/{id}/verify", cairn).with(as("ATTESTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chainState").value("CHAIN_INTACT"))
                .andExpect(jsonPath("$.signatureState").value("SIGNATURE_INVALID"))
                .andExpect(jsonPath("$.trustState").value("DISTRUSTED"))
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.signatureFailures[*].status", Matchers.hasItem("REVOKED_KEY")));
    }

    private SignatureEnvelope envelope(String cairn, TestBuilder builder, String predicate) throws org.bouncycastle.crypto.CryptoException {
        String canonical = CanonicalJson.write(readTree(predicate));
        return builder.keys().attestationEnvelope(UUID.fromString(cairn), builder.name(), "BUILD",
                canonical, SIGNED_NOTE);
    }

    private JsonNode readTree(String json) {
        return mapper.readTree(json);
    }

    private ResultActions postEnvelope(String cairn, String ifMatch, String builderName, String keyId,
                                       String payloadDigest, String mlDsa, String ed25519) throws Exception {
        return mvc.perform(post("/api/v1/cairns/{id}/attestations", cairn)
                .with(as("ATTESTOR"))
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.IF_MATCH, ifMatch)
                .content("""
                        {"kind":"BUILD","builder":"%s","predicate":{"a":1},
                         "signatures":[{"keyId":"%s","version":2,"suite":"hybrid-ml-dsa-65+ed25519",
                                        "payloadDigest":"%s","mlDsa":"%s","ed25519":"%s"}],
                         "note":"%s"}
                        """.formatted(builderName, keyId, payloadDigest, mlDsa, ed25519, SIGNED_NOTE)));
    }
}
