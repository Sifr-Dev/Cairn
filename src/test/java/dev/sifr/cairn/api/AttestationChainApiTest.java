package dev.sifr.cairn.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * The chain behaviour that makes this registry worth having: append requires a
 * precondition, each link commits to its predecessor, and verification recomputes
 * from stored bytes so an out-of-band edit is caught.
 */
class AttestationChainApiTest extends AbstractApiTest {

    @Test
    void appendWithoutIfMatchReturns428() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);

        mvc.perform(post("/api/v1/cairns/{id}/attestations", id)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"BUILD\",\"builder\":\"b\",\"predicate\":{\"a\":1}}"))
                .andExpect(status().isPreconditionRequired())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/precondition-required"))
                .andExpect(header().doesNotExist(HttpHeaders.ETAG));
    }

    @Test
    void appendWithStaleIfMatchReturns412AndCurrentETag() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);

        mvc.perform(post("/api/v1/cairns/{id}/attestations", id)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.IF_MATCH, "\"v41\"")
                        .content("{\"kind\":\"BUILD\",\"builder\":\"b\",\"predicate\":{\"a\":1}}"))
                .andExpect(status().isPreconditionFailed())
                .andExpect(header().string(HttpHeaders.ETAG, "\"v0\""))
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/precondition-failed"));
    }

    @Test
    void malformedIfMatchReturns400() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);

        mvc.perform(post("/api/v1/cairns/{id}/attestations", id)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.IF_MATCH, "not-an-etag")
                        .content("{\"kind\":\"BUILD\",\"builder\":\"b\",\"predicate\":{\"a\":1}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid If-Match"));
    }

    @Test
    void appendLinksToGenesisAndAdvancesETag() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        JsonNode cairnBefore = json(mvc.perform(get("/api/v1/cairns/{id}", id).with(as("READER")))
                .andReturn());

        MvcResult result = append(id, "\"v0\"", "{\"b\":2,\"a\":1}")
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.ETAG, "\"v1\""))
                .andReturn();

        JsonNode attestation = json(result);
        assertThat(attestation.get("sequence").asLong()).isEqualTo(1);
        assertThat(attestation.get("prevHash").stringValue())
                .isEqualTo(cairnBefore.get("cairn").get("genesisHash").stringValue());
        assertThat(attestation.get("entryHash").stringValue()).matches("[0-9a-f]{64}");
        // Client key order was b,a; the stored canonical payload is sorted.
        assertThat(attestation.get("predicate").toString()).isEqualTo("{\"a\":1,\"b\":2}");
        assertThat(attestation.get("signatureCount").asInt()).isEqualTo(1);
    }

    @Test
    void secondAppendCommitsToFirstEntryHash() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        JsonNode first = json(append(id, "\"v0\"", "{\"step\":1}").andExpect(status().isCreated()).andReturn());
        JsonNode second = json(append(id, "\"v1\"", "{\"step\":2}").andExpect(status().isCreated()).andReturn());

        assertThat(second.get("sequence").asLong()).isEqualTo(2);
        assertThat(second.get("prevHash").stringValue()).isEqualTo(first.get("entryHash").stringValue());
        assertThat(second.get("entryHash").stringValue()).isNotEqualTo(first.get("entryHash").stringValue());
    }

    @Test
    void verifyReportsChainIntactAndLegacySignatureState() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        append(id, "\"v0\"", "{\"step\":1}").andExpect(status().isCreated());
        append(id, "\"v1\"", "{\"step\":2}").andExpect(status().isCreated());

        mvc.perform(post("/api/v1/cairns/{id}/verify", id).with(as("ATTESTOR")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"v3\""))
                .andExpect(jsonPath("$.outcome").value("CHAIN_INTACT"))
                .andExpect(jsonPath("$.chainState").value("CHAIN_INTACT"))
                .andExpect(jsonPath("$.entriesChecked").value(2))
                .andExpect(jsonPath("$.failures").isEmpty())
                .andExpect(jsonPath("$.signatureState").value("LEGACY_UNVERIFIED"))
                .andExpect(jsonPath("$.trustState").value("CHAIN_ONLY"))
                .andExpect(jsonPath("$.status").value("CHAIN_INTACT"))
                .andExpect(jsonPath("$.computedHeadHash").isNotEmpty())
                .andExpect(jsonPath("$.recordedHeadHash").isNotEmpty())
                .andExpect(jsonPath("$.durationMicros").isNumber());

        mvc.perform(get("/api/v1/cairns/{id}", id).with(as("READER")))
                .andExpect(jsonPath("$.cairn.status").value("CHAIN_INTACT"))
                .andExpect(jsonPath("$.cairn.trustState").value("CHAIN_ONLY"))
                .andExpect(jsonPath("$.cairn.lastVerifiedBy").value("test-attestor"))
                .andExpect(jsonPath("$.attestations.length()").value(2));
    }

    @Test
    void verifyWithoutAttestationsIsEmptyAndLeavesStatusUnverified() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);

        mvc.perform(post("/api/v1/cairns/{id}/verify", id).with(as("ATTESTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("EMPTY"))
                .andExpect(jsonPath("$.entriesChecked").value(0))
                .andExpect(jsonPath("$.status").value("UNVERIFIED"));
    }

    @Test
    void outOfBandPayloadEditIsDetectedAndBlocksFurtherAppends() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        append(id, "\"v0\"", "{\"artifact\":\"trusted\"}").andExpect(status().isCreated());

        // Simulate an operator or attacker editing the row directly.
        int updated = jdbc.update("UPDATE attestation SET payload_json = ? WHERE cairn_id = ?",
                "{\"artifact\":\"tampered\"}", UUID.fromString(id));
        assertThat(updated).isEqualTo(1);

        mvc.perform(post("/api/v1/cairns/{id}/verify", id).with(as("ATTESTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("CHAIN_BROKEN"))
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failures[*].code",
                        org.hamcrest.Matchers.hasItem("PAYLOAD_DIGEST_MISMATCH")));

        mvc.perform(post("/api/v1/cairns/{id}/attestations", id)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.IF_MATCH, currentETag(id))
                        .content("{\"kind\":\"BUILD\",\"builder\":\"b\",\"predicate\":{\"a\":1}}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/invalid-state"));
    }

    @Test
    void revokedCairnRejectsAppendsAndCannotBeRevokedTwice() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);

        mvc.perform(post("/api/v1/cairns/{id}/revoke", id)
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"producer retracted the release\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"))
                .andExpect(jsonPath("$.revocationReason").value("producer retracted the release"));

        mvc.perform(post("/api/v1/cairns/{id}/revoke", id)
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"again\"}"))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/v1/cairns/{id}/attestations", id)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.IF_MATCH, "\"v1\"")
                        .content("{\"kind\":\"BUILD\",\"builder\":\"b\",\"predicate\":{\"a\":1}}"))
                .andExpect(status().isConflict());
    }

    @Test
    void singleAttestationCanBeFetchedBySequence() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        append(id, "\"v0\"", "{\"step\":1}").andExpect(status().isCreated());

        mvc.perform(get("/api/v1/cairns/{id}/attestations/{sequence}", id, 1).with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sequence").value(1));

        mvc.perform(get("/api/v1/cairns/{id}/attestations/{sequence}", id, 2).with(as("READER")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/attestation-not-found"));
    }

    @Test
    void oversizedPredicateIsRejected() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);

        mvc.perform(post("/api/v1/cairns/{id}/attestations", id)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.IF_MATCH, "\"v0\"")
                        .content("{\"kind\":\"BUILD\",\"builder\":\"b\",\"predicate\":{\"blob\":\""
                                + "x".repeat(66_000) + "\"}}"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/payload-too-large"));
    }

    @Test
    void attestationListIsPaginatedInChainOrder() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        append(id, "\"v0\"", "{\"step\":1}").andExpect(status().isCreated());
        append(id, "\"v1\"", "{\"step\":2}").andExpect(status().isCreated());
        append(id, "\"v2\"", "{\"step\":3}").andExpect(status().isCreated());

        mvc.perform(get("/api/v1/cairns/{id}/attestations", id)
                        .param("page", "1").param("size", "2").with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].sequence").value(3));
    }
}
