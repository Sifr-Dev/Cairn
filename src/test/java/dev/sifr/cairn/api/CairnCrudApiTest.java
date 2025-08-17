package dev.sifr.cairn.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class CairnCrudApiTest extends AbstractApiTest {

    @Test
    void createReturns201WithLocationAndETag() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/cairns")
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"pkg:maven/org.example/app@1.4.2","subjectDigest":"%s",
                                 "mediaType":"%s","description":"release build"}
                                """.formatted(DIGEST_A, MEDIA_TYPE)))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.ETAG, "\"v0\""))
                .andExpect(header().string(HttpHeaders.LOCATION, Matchers.matchesPattern("/api/v1/cairns/[0-9a-f-]{36}")))
                .andExpect(jsonPath("$.subject").value("pkg:maven/org.example/app@1.4.2"))
                .andExpect(jsonPath("$.status").value("UNVERIFIED"))
                .andExpect(jsonPath("$.attestationCount").value(0))
                .andExpect(jsonPath("$.createdBy").value("test-attestor"))
                .andReturn();

        var body = json(result);
        assertThat(body.get("genesisHash").stringValue())
                .hasSize(64)
                .isEqualTo(body.get("headHash").stringValue());
        assertThat(body.get("createdAt").stringValue()).isNotBlank();
    }

    @Test
    void getReturnsRepresentationWithValidator() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);

        mvc.perform(get("/api/v1/cairns/{id}", id).with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"v0\""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, Matchers.containsString("no-cache")))
                .andExpect(jsonPath("$.cairn.id").value(id))
                .andExpect(jsonPath("$.attestations").isEmpty());
    }

    @Test
    void matchingIfNoneMatchReturns304WithoutBody() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        String etag = currentETag(id);

        MvcResult result = mvc.perform(get("/api/v1/cairns/{id}", id)
                        .with(as("READER"))
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified())
                .andExpect(header().string(HttpHeaders.ETAG, etag))
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).isEmpty();
    }

    @Test
    void staleIfNoneMatchReturns200() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        mvc.perform(get("/api/v1/cairns/{id}", id)
                        .with(as("READER"))
                        .header(HttpHeaders.IF_NONE_MATCH, "\"v99\""))
                .andExpect(status().isOk());
    }

    @Test
    void unknownCairnReturns404Problem() throws Exception {
        mvc.perform(get("/api/v1/cairns/{id}", "00000000-0000-0000-0000-000000000000").with(as("READER")))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Cairn not found"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/cairn-not-found"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void duplicateSubjectAndDigestReturns409() throws Exception {
        createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        mvc.perform(post("/api/v1/cairns")
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"pkg:maven/org.example/app@1.4.2","subjectDigest":"%s","mediaType":"%s"}
                                """.formatted(DIGEST_A, MEDIA_TYPE)))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/duplicate-cairn"));
    }

    @Test
    void invalidFieldsReturn400WithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/cairns")
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"not-a-uri","subjectDigest":"md5:abc","mediaType":"nonsense"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/validation"))
                .andExpect(jsonPath("$.errors[*].field", Matchers.hasItems("subject", "subjectDigest", "mediaType")));
    }

    @Test
    void malformedJsonReturns400Problem() throws Exception {
        mvc.perform(post("/api/v1/cairns")
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Malformed request body"));
    }

    @Test
    void unsupportedMediaTypeReturns415Problem() throws Exception {
        mvc.perform(post("/api/v1/cairns")
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("subject"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void wrongMethodReturns405Problem() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        mvc.perform(delete("/api/v1/cairns/{id}", id).with(as("ADMIN")))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void unknownPathReturns404Problem() throws Exception {
        mvc.perform(get("/api/v1/does-not-exist").with(as("READER")))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void malformedIdentifierReturns400Problem() throws Exception {
        mvc.perform(get("/api/v1/cairns/not-a-uuid").with(as("READER")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void suppliedCorrelationIdIsEchoed() throws Exception {
        String correlationId = "test-correlation-1234";
        mvc.perform(get("/api/v1/cairns/{id}", "00000000-0000-0000-0000-000000000000")
                        .with(as("READER"))
                        .header("X-Request-Id", correlationId))
                .andExpect(status().isNotFound())
                .andExpect(header().string("X-Request-Id", correlationId))
                .andExpect(jsonPath("$.correlationId").value(correlationId));
    }

    @Test
    void missingCorrelationIdIsGenerated() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/cairns/{id}", "00000000-0000-0000-0000-000000000000")
                        .with(as("READER")))
                .andExpect(status().isNotFound())
                .andReturn();
        String generated = result.getResponse().getHeader("X-Request-Id");
        assertThat(generated).isNotNull().hasSize(36);
    }

    @Test
    void rejectionDoesNotLeakInternalExceptionText() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        MvcResult result = mvc.perform(post("/api/v1/cairns/{id}/attestations", id)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.IF_MATCH, "\"v0\"")
                        .content("{\"kind\":\"BUILD\",\"builder\":\"b\",\"predicate\":[1,2]}"))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain("java.")
                .doesNotContain("Exception");
    }

    @Test
    void etagChangesOnlyWhenStateChanges() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        String first = currentETag(id);
        mvc.perform(get("/api/v1/cairns/{id}", id).with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, first));
    }
}
