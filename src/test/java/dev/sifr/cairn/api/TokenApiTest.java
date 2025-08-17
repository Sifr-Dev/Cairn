package dev.sifr.cairn.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.sifr.cairn.security.TokenService;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * End-to-end authentication: a token minted by the embedded issuer must decode,
 * carry the right authorities and be accepted by the API.
 */
class TokenApiTest extends AbstractApiTest {

    @Autowired
    private TokenService tokenService;

    @Test
    void issuesTokenWithRolesAndExpiry() throws Exception {
        mvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clientId":"cairn-attestor","clientSecret":"attestor-dev-secret"}
                                """))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresInSeconds").value(Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.roles[0]").value("ATTESTOR"));
    }

    @Test
    void rejectsWrongSecretWithProblemDetail() throws Exception {
        mvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clientId":"cairn-attestor","clientSecret":"wrong"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("invalid client credentials"));
    }

    @Test
    void rejectsUnknownClient() throws Exception {
        mvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clientId":"nobody","clientSecret":"whatever"}
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenRequestRequiresBothFields() throws Exception {
        mvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"cairn-reader\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", Matchers.hasItem("clientSecret")));
    }

    @Test
    void issuedReaderTokenAuthenticatesAgainstReadEndpoint() throws Exception {
        String token = tokenService.issue("cairn-reader", "reader-dev-secret").value();

        mvc.perform(get("/api/v1/cairns").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/cairns")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"pkg:maven/org.example/app@1.4.2","subjectDigest":"%s","mediaType":"%s"}
                                """.formatted(DIGEST_A, MEDIA_TYPE)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminTokenExpandsToEveryRole() throws Exception {
        String token = tokenService.issue("cairn-admin", "admin-dev-secret").value();

        mvc.perform(get("/api/v1/admin/stats").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        // Admin must also satisfy methods that require the lower roles.
        mvc.perform(get("/api/v1/cairns").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());
    }
}
