package dev.sifr.cairn.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.sifr.cairn.domain.KeyPurpose;
import dev.sifr.cairn.domain.SignatureSuite;
import dev.sifr.cairn.support.HybridTestKeys;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class BuilderApiTest extends AbstractApiTest {

    @Test
    void adminRegistersBuilderAndKeyWhileReaderIsForbidden() throws Exception {
        mvc.perform(post("/api/v1/builders")
                        .with(as("READER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"reader-builder\"}"))
                .andExpect(status().isForbidden());

        TestBuilder builder = registerBuilder("api-builder");

        mvc.perform(get("/api/v1/builders").with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", hasItem("api-builder")));

        mvc.perform(get("/api/v1/builders/{id}/keys", builder.id()).with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].keyId").value(builder.keys().keyId()))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$[0].suite").value("HYBRID_ML_DSA_65_ED25519"));
    }

    @Test
    void duplicateBuilderAndDuplicateKeyAreConflicts() throws Exception {
        TestBuilder builder = registerBuilder("duplicate-builder");

        mvc.perform(post("/api/v1/builders")
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"duplicate-builder\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/duplicate-builder"));

        HybridTestKeys second = HybridTestKeys.generate(builder.keys().keyId());
        Instant notBefore = Instant.parse("2025-04-15T00:00:00Z");
        HybridTestKeys.RegistrationProof proof = second.registrationProof(builder.id(), builder.name(),
                KeyPurpose.BOTH, notBefore, null);
        mvc.perform(post("/api/v1/builders/{id}/keys", builder.id())
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(keyBody(second, proof, notBefore)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/duplicate-key"));
    }

    @Test
    void badRegistrationProofIsRejected() throws Exception {
        MvcResult created = mvc.perform(post("/api/v1/builders")
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"bad-proof-builder\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID id = UUID.fromString(json(created).get("id").stringValue());

        HybridTestKeys keys = HybridTestKeys.generate("bad-proof-key");
        Instant notBefore = Instant.parse("2025-04-15T00:00:00Z");
        HybridTestKeys.RegistrationProof proof = keys.registrationProof(id, "bad-proof-builder",
                KeyPurpose.BOTH, notBefore, null);
        mvc.perform(post("/api/v1/builders/{id}/keys", id)
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"keyId":"%s","suite":"%s","purpose":"BOTH",
                                 "ed25519PublicKey":"%s","mlDsaPublicKey":"%s","notBefore":"%s",
                                 "mlDsaProof":"%s","ed25519Proof":"%s"}
                                """.formatted(keys.keyId(), SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire(),
                                keys.ed25519PublicKey(), keys.mlDsaPublicKey(), notBefore,
                                HybridTestKeys.corrupt(proof.mlDsaProof()), proof.ed25519Proof())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.signatureStatus").value("INVALID_ML_DSA"));
    }

    @Test
    void revokedKeyCannotBeRevokedTwiceAndUnknownBuilderIs404() throws Exception {
        TestBuilder builder = registerBuilder("revoke-builder");

        mvc.perform(post("/api/v1/builders/{id}/keys/{keyId}/revoke", builder.id(),
                        builder.keys().keyId())
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"retired by operator\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"))
                .andExpect(jsonPath("$.revocationReason").value("retired by operator"));

        mvc.perform(post("/api/v1/builders/{id}/keys/{keyId}/revoke", builder.id(),
                        builder.keys().keyId())
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"again\"}"))
                .andExpect(status().isConflict());

        mvc.perform(get("/api/v1/builders/{id}", UUID.randomUUID()).with(as("READER")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/builder-not-found"));
    }

    @Test
    void rotationReturnsNewAndRetiredKeys() throws Exception {
        TestBuilder builder = registerBuilder("rotation-api-builder");
        HybridTestKeys replacement = HybridTestKeys.generate("rotation-api-key-2");
        Instant notBefore = Instant.parse("2025-05-06T00:00:00Z");
        HybridTestKeys.RegistrationProof proof = replacement.registrationProof(builder.id(),
                builder.name(), KeyPurpose.BOTH, notBefore, null);

        mvc.perform(post("/api/v1/builders/{id}/keys/{keyId}/rotate", builder.id(),
                        builder.keys().keyId())
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"keyId":"%s","suite":"hybrid-ml-dsa-65+ed25519","purpose":"BOTH",
                                 "ed25519PublicKey":"%s","mlDsaPublicKey":"%s","notBefore":"%s",
                                 "mlDsaProof":"%s","ed25519Proof":"%s"}
                                """.formatted(replacement.keyId(),
                                replacement.ed25519PublicKey(), replacement.mlDsaPublicKey(),
                                notBefore, proof.mlDsaProof(), proof.ed25519Proof())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.replacement.keyId").value(replacement.keyId()))
                .andExpect(jsonPath("$.replacement.status").value("ACTIVE"))
                .andExpect(jsonPath("$.retired.keyId").value(builder.keys().keyId()))
                .andExpect(jsonPath("$.retired.status").value("RETIRED"));

        mvc.perform(get("/api/v1/builders/{id}/keys", builder.id()).with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.keyId=='" + replacement.keyId() + "')].status")
                        .value("ACTIVE"));
    }

    private static String keyBody(HybridTestKeys keys,
                                  HybridTestKeys.RegistrationProof proof, Instant notBefore) {
        return """
                {"keyId":"%s","suite":"%s","purpose":"BOTH",
                 "ed25519PublicKey":"%s","mlDsaPublicKey":"%s","notBefore":"%s",
                 "mlDsaProof":"%s","ed25519Proof":"%s"}
                """.formatted(keys.keyId(), SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire(),
                keys.ed25519PublicKey(), keys.mlDsaPublicKey(), notBefore,
                proof.mlDsaProof(), proof.ed25519Proof());
    }
}
