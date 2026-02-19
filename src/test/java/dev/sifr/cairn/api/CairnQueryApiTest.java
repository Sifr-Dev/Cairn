package dev.sifr.cairn.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class CairnQueryApiTest extends AbstractApiTest {

    @Test
    void emptyRegistryReturnsEmptyPage() throws Exception {
        mvc.perform(get("/api/v1/cairns").with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(header().string("X-Total-Count", "0"));
    }

    @Test
    void filtersByDigest() throws Exception {
        createCairn("pkg:maven/org.example/one@1.0.0", DIGEST_A);
        createCairn("pkg:maven/org.example/two@2.0.0", DIGEST_B);

        mvc.perform(get("/api/v1/cairns").param("digest", DIGEST_A).with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].subject").value("pkg:maven/org.example/one@1.0.0"));
    }

    @Test
    void filtersBySubjectAndStatus() throws Exception {
        String id = createCairn("pkg:maven/org.example/one@1.0.0", DIGEST_A);
        createCairn("pkg:maven/org.example/two@2.0.0", DIGEST_B);
        append(id, "\"v0\"", "{\"a\":1}").andExpect(status().isCreated());
        mvc.perform(post("/api/v1/cairns/{id}/verify", id).with(as("ATTESTOR")))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/cairns")
                        .param("subject", "pkg:maven/org.example/one@1.0.0")
                        .param("status", "CHAIN_INTACT")
                        .with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].status").value("CHAIN_INTACT"));

        mvc.perform(get("/api/v1/cairns").param("status", "REVOKED").with(as("READER")))
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void paginationIsStableAndReportsMetadata() throws Exception {
        for (int i = 0; i < 5; i++) {
            createCairn("pkg:maven/org.example/app-" + i + "@1.0.0", "sha256:" + Integer.toHexString(i).repeat(64));
        }

        mvc.perform(get("/api/v1/cairns").param("page", "0").param("size", "2").with(as("READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalItems").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(header().string("X-Total-Count", "5"));

        mvc.perform(get("/api/v1/cairns").param("page", "2").param("size", "2").with(as("READER")))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void invalidDigestFilterReturns400() throws Exception {
        mvc.perform(get("/api/v1/cairns").param("digest", "sha256:short").with(as("READER")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("https://cairn.dev/problems/validation"))
                .andExpect(jsonPath("$.errors[0].field").value("digest"));
    }

    @Test
    void pageSizeAboveLimitReturns400() throws Exception {
        mvc.perform(get("/api/v1/cairns").param("size", "101").with(as("READER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("size"));
    }

    @Test
    void negativePageReturns400() throws Exception {
        mvc.perform(get("/api/v1/cairns").param("page", "-1").with(as("READER")))
                .andExpect(status().isBadRequest());
    }
}
