package dev.sifr.cairn.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.sifr.cairn.domain.CanonicalJson;
import dev.sifr.cairn.domain.ChainHasher;
import dev.sifr.cairn.domain.KeyPurpose;
import dev.sifr.cairn.domain.SignatureEnvelope;
import dev.sifr.cairn.support.HybridTestKeys;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * External checkpoint semantics: a valid checkpoint promotes a signed chain to
 * TRUSTED; a complete re-forge keeps the chain internally intact but contradicts
 * the checkpoint. The checkpoint key is independent from the attestation key so a
 * builder compromise does not silently re-anchor history.
 */
@TestPropertySource(properties = "cairn.trust.mode=STRICT")
class CheckpointApiTest extends AbstractApiTest {

    @Test
    void signedCheckpointPromotesChainToTrusted() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/checkpoint@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("checkpoint-builder");
        TestBuilder authority = registerBuilder("checkpoint-authority");
        appendSigned(cairn, "\"v0\"", "{\"step\":1}", builder).andExpect(status().isCreated());

        submitCheckpoint(cairn, authority).andExpect(status().isCreated())
                .andExpect(jsonPath("$.checkpointSequence").value(1))
                .andExpect(jsonPath("$.keyId").value(authority.keys().keyId()));

        mvc.perform(post("/api/v1/cairns/{id}/verify", cairn).with(as("ATTESTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chainState").value("CHAIN_INTACT"))
                .andExpect(jsonPath("$.signatureState").value("SIGNATURE_VERIFIED"))
                .andExpect(jsonPath("$.checkpointState").value("CHECKPOINT_VERIFIED"))
                .andExpect(jsonPath("$.trustState").value("TRUSTED"))
                .andExpect(jsonPath("$.status").value("TRUSTED"))
                .andExpect(jsonPath("$.checkpoint.sequence").value(1));

        mvc.perform(get("/api/v1/cairns/{id}/checkpoints", cairn).with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void completeReforgeIsDetectedByTheSignedCheckpoint() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/reforge@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("reforge-builder");
        TestBuilder authority = registerBuilder("reforge-authority");
        appendSigned(cairn, "\"v0\"", "{\"artifact\":\"original\"}", builder).andExpect(status().isCreated());
        submitCheckpoint(cairn, authority).andExpect(status().isCreated());

        // Simulate an attacker with database write access and the builder key: rewrite
        // the attestation, recompute every hash, head and count, and leave the
        // externally signed checkpoint untouched.
        String forgedPayload = CanonicalJson.write(mapper.readTree("{\"artifact\":\"forged\"}"));
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT seq_no, note, prev_hash FROM attestation WHERE cairn_id = ?", UUID.fromString(cairn));
        long sequence = ((Number) row.get("seq_no")).longValue();
        String note = (String) row.get("note");
        String forgedDigest = ChainHasher.sha256Hex(forgedPayload);
        SignatureEnvelope forgedSignature = builder.keys().attestationEnvelope(UUID.fromString(cairn),
                builder.name(), "BUILD", forgedPayload, note);
        String signaturesJson = SignatureEnvelope.toCanonicalJson(java.util.List.of(forgedSignature));
        String newEntryHash = ChainHasher.entryHash(cairn, sequence, "BUILD", builder.name(),
                forgedDigest, signaturesJson, note, (String) row.get("prev_hash"));
        jdbc.update("""
                UPDATE attestation SET payload_json = ?, payload_digest = ?, signatures_json = ?,
                       entry_hash = ? WHERE cairn_id = ?
                """, forgedPayload, forgedDigest, signaturesJson, newEntryHash, UUID.fromString(cairn));
        jdbc.update("UPDATE cairn SET head_hash = ? WHERE id = ?", newEntryHash, UUID.fromString(cairn));

        mvc.perform(post("/api/v1/cairns/{id}/verify", cairn).with(as("ATTESTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chainState").value("CHAIN_INTACT"))
                .andExpect(jsonPath("$.signatureState").value("SIGNATURE_VERIFIED"))
                .andExpect(jsonPath("$.checkpointState").value("CHECKPOINT_MISMATCH"))
                .andExpect(jsonPath("$.trustState").value("DISTRUSTED"))
                .andExpect(jsonPath("$.status").value("FAILED"));
    }

    @Test
    void staleCheckpointSequenceIsRejected() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/stale@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("stale-builder");
        TestBuilder authority = registerBuilder("stale-authority");
        appendSigned(cairn, "\"v0\"", "{\"step\":1}", builder).andExpect(status().isCreated());
        submitCheckpoint(cairn, authority).andExpect(status().isCreated());

        JsonNode document = checkpointDocument(cairn);
        HybridTestKeys.CheckpointSignature signature = authority.keys().checkpoint(UUID.fromString(cairn),
                1, document.get("headHash").stringValue(), document.get("attestationCount").asInt());
        mvc.perform(post("/api/v1/cairns/{id}/checkpoints", cairn)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkpointBody(1, authority.keys().keyId(), signature)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/checkpoint-conflict"));
    }

    @Test
    void badCheckpointSignatureIsRejected() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/badcp@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("badcp-builder");
        TestBuilder authority = registerBuilder("badcp-authority");
        appendSigned(cairn, "\"v0\"", "{\"step\":1}", builder).andExpect(status().isCreated());

        JsonNode document = checkpointDocument(cairn);
        HybridTestKeys.CheckpointSignature signature = authority.keys().checkpoint(UUID.fromString(cairn),
                document.get("checkpointSequence").asLong(), document.get("headHash").stringValue(),
                document.get("attestationCount").asInt());
        mvc.perform(post("/api/v1/cairns/{id}/checkpoints", cairn)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkpointBody(document.get("checkpointSequence").asLong(),
                                authority.keys().keyId(), new HybridTestKeys.CheckpointSignature(
                                        HybridTestKeys.corrupt(signature.mlDsa()), signature.ed25519()))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.signatureStatus").value("INVALID_ML_DSA"));
    }

    @Test
    void checkpointKeyMustBeCheckpointPurpose() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/purpose@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("purpose-builder");
        TestBuilder attestationOnly = addKey(builder, "purpose-builder-attestation", KeyPurpose.ATTESTATION);
        appendSigned(cairn, "\"v0\"", "{\"step\":1}", builder).andExpect(status().isCreated());

        JsonNode document = checkpointDocument(cairn);
        HybridTestKeys.CheckpointSignature signature = attestationOnly.keys().checkpoint(UUID.fromString(cairn),
                document.get("checkpointSequence").asLong(), document.get("headHash").stringValue(),
                document.get("attestationCount").asInt());
        mvc.perform(post("/api/v1/cairns/{id}/checkpoints", cairn)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkpointBody(document.get("checkpointSequence").asLong(),
                                attestationOnly.keys().keyId(), signature)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.signatureStatus").value("WRONG_PURPOSE"));
    }

    @Test
    void checkpointWithUnknownOrRevokedKeyIsRejected() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/cpkey@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("cpkey-builder");
        TestBuilder authority = registerBuilder("cpkey-authority");
        appendSigned(cairn, "\"v0\"", "{\"step\":1}", builder).andExpect(status().isCreated());

        JsonNode document = checkpointDocument(cairn);
        long sequence = document.get("checkpointSequence").asLong();
        HybridTestKeys.CheckpointSignature signature = authority.keys().checkpoint(UUID.fromString(cairn),
                sequence, document.get("headHash").stringValue(), document.get("attestationCount").asInt());

        mvc.perform(post("/api/v1/cairns/{id}/checkpoints", cairn)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkpointBody(sequence, "missing-key", signature)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.signatureStatus").value("UNKNOWN_KEY"));

        mvc.perform(post("/api/v1/builders/{id}/keys/{keyId}/revoke", authority.id(),
                        authority.keys().keyId())
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"checkpoint key compromised\"}"))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/cairns/{id}/checkpoints", cairn)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkpointBody(sequence, authority.keys().keyId(), signature)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.signatureStatus").value("REVOKED_KEY"));
    }

    private JsonNode checkpointDocument(String cairn) throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/cairns/{id}/checkpoint", cairn).with(as("READER")))
                .andExpect(status().isOk())
                .andReturn();
        return json(result);
    }

    private org.springframework.test.web.servlet.ResultActions submitCheckpoint(String cairn, TestBuilder authority)
            throws Exception {
        JsonNode document = checkpointDocument(cairn);
        long sequence = document.get("checkpointSequence").asLong();
        String headHash = document.get("headHash").stringValue();
        int count = document.get("attestationCount").asInt();
        HybridTestKeys.CheckpointSignature signature = authority.keys().checkpoint(
                UUID.fromString(cairn), sequence, headHash, count);
        return mvc.perform(post("/api/v1/cairns/{id}/checkpoints", cairn)
                .with(as("ATTESTOR"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(checkpointBody(sequence, authority.keys().keyId(), signature)));
    }

    private static String checkpointBody(long sequence, String keyId,
                                         HybridTestKeys.CheckpointSignature signature) {
        return """
                {"checkpointSequence":%d,"keyId":"%s","mlDsaSignature":"%s","ed25519Signature":"%s"}
                """.formatted(sequence, keyId, signature.mlDsa(), signature.ed25519());
    }
}
