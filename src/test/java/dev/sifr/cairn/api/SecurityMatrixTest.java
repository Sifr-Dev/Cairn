package dev.sifr.cairn.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * The authorisation matrix, exercised through the real filter chain. Each role is
 * tested against an operation the other roles own, so a missing {@code @PreAuthorize}
 * or an over-broad URL rule fails a test.
 */
class SecurityMatrixTest extends AbstractApiTest {

    @Test
    void missingTokenReturns401ProblemWithChallenge() throws Exception {
        mvc.perform(get("/api/v1/cairns"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                        org.hamcrest.Matchers.containsString("Bearer")))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void malformedTokenReturns401() throws Exception {
        mvc.perform(get("/api/v1/cairns").header(HttpHeaders.AUTHORIZATION, "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Unauthorized"));
    }

    @Test
    void readerCanRead() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        mvc.perform(get("/api/v1/cairns/{id}", id).with(as("READER"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/cairns").with(as("READER"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/cairns/{id}/attestations", id).with(as("READER"))).andExpect(status().isOk());
    }

    @Test
    void readerCannotCreate() throws Exception {
        mvc.perform(post("/api/v1/cairns")
                        .with(as("READER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"pkg:maven/org.example/app@1.4.2","subjectDigest":"%s","mediaType":"%s"}
                                """.formatted(DIGEST_A, MEDIA_TYPE)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Forbidden"));
    }

    @Test
    void readerCannotAppendOrVerify() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);

        // Authorisation runs before the If-Match check, so this is 403 and not 428.
        mvc.perform(post("/api/v1/cairns/{id}/attestations", id)
                        .with(as("READER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"BUILD\",\"builder\":\"b\",\"predicate\":{\"a\":1}}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/cairns/{id}/verify", id).with(as("READER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void readerCannotRevokeOrReadAdminStats() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);

        mvc.perform(post("/api/v1/cairns/{id}/revoke", id)
                        .with(as("READER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"nope\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/admin/stats").with(as("READER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void attestorCanWriteButCannotAdminister() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        mvc.perform(post("/api/v1/cairns/{id}/attestations", id)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.IF_MATCH, "\"v0\"")
                        .content("{\"kind\":\"BUILD\",\"builder\":\"b\",\"predicate\":{\"a\":1}}"))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/v1/cairns/{id}/revoke", id)
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"not my call\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/admin/stats").with(as("ATTESTOR")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCarriesEveryRole() throws Exception {
        mvc.perform(post("/api/v1/cairns")
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"pkg:maven/org.example/admin@1.0.0","subjectDigest":"%s","mediaType":"%s"}
                                """.formatted(DIGEST_A, MEDIA_TYPE)))
                .andExpect(status().isCreated());

        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_B);
        mvc.perform(post("/api/v1/cairns/{id}/verify", id).with(as("ADMIN")))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/cairns/{id}/revoke", id)
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"withdrawn\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/stats").with(as("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chainVersion").value("cairn-chain-v1"));
    }

    @Test
    void tokenWithUnknownRoleHasNoAccess() throws Exception {
        mvc.perform(get("/api/v1/cairns")
                        .with(org.springframework.security.test.web.servlet.request
                                .SecurityMockMvcRequestPostProcessors.jwt()
                                .authorities(new org.springframework.security.core.authority
                                        .SimpleGrantedAuthority("ROLE_AUDITOR"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void actuatorHealthIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void actuatorInfoIsPublicButMetricsAreNot() throws Exception {
        mvc.perform(get("/actuator/info")).andExpect(status().isOk());
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
    }
}
