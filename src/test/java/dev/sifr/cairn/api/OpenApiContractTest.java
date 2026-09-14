package dev.sifr.cairn.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The committed {@code openapi.json} is the published contract. This test compares
 * it with the spec the running application generates: adding, removing or renaming
 * a route without updating the contract fails the build.
 *
 * <p>The generated document is always written to {@code target/openapi.json}, which
 * is what {@code scripts/refresh-openapi.sh} copies into the repository.
 */
class OpenApiContractTest extends AbstractApiTest {

    private static final Set<String> HTTP_METHODS =
            Set.of("get", "post", "put", "delete", "patch", "head", "options", "trace");

    @Test
    void generatedSpecMatchesCommittedContract() throws Exception {
        String body = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/openapi.json"), body);

        Path committedPath = Path.of("openapi.json");
        assertThat(committedPath)
                .as("openapi.json must be committed at the repository root; run scripts/refresh-openapi.sh")
                .exists();

        JsonNode live = mapper.readTree(body);
        JsonNode committed = mapper.readTree(Files.readString(committedPath));
        assertThat(routes(live))
                .as("route set differs from openapi.json; refresh the contract")
                .isEqualTo(routes(committed));
    }

    @Test
    void specDocumentsEveryOperationCompletely() throws Exception {
        JsonNode spec = mapper.readTree(mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        assertThat(spec.get("openapi").stringValue()).startsWith("3.");
        assertThat(spec.get("info").get("version").stringValue())
                .isEqualTo(System.getProperty("cairn.version", "unknown"));
        assertThat(spec.get("components").get("securitySchemes").get("bearer-jwt").get("scheme").stringValue())
                .isEqualTo("bearer");

        for (var path : spec.get("paths").properties()) {
            for (var operation : path.getValue().properties()) {
                if (!HTTP_METHODS.contains(operation.getKey())) {
                    continue;
                }
                String label = operation.getKey().toUpperCase() + " " + path.getKey();
                assertThat(operation.getValue().get("operationId")).as(label + " operationId").isNotNull();
                assertThat(operation.getValue().get("tags")).as(label + " tags").isNotNull();
                assertThat(operation.getValue().get("responses").properties()).as(label + " responses").isNotEmpty();
            }
        }
    }

    @Test
    void contractContainsTheDocumentedCoreRoutes() throws Exception {
        JsonNode spec = mapper.readTree(mvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString());

        assertThat(routes(spec)).contains(
                "GET /api/v1/cairns",
                "POST /api/v1/cairns",
                "GET /api/v1/cairns/{id}",
                "GET /api/v1/cairns/{id}/attestations",
                "GET /api/v1/cairns/{id}/attestations/{sequence}",
                "POST /api/v1/cairns/{id}/attestations",
                "POST /api/v1/cairns/{id}/verify",
                "POST /api/v1/cairns/{id}/revoke",
                "POST /api/v1/auth/token",
                "GET /api/v1/admin/stats");
    }

    private static Set<String> routes(JsonNode spec) {
        Set<String> routes = new TreeSet<>();
        JsonNode paths = spec.get("paths");
        if (paths == null) {
            return routes;
        }
        for (var pathEntry : paths.properties()) {
            for (var operation : pathEntry.getValue().properties()) {
                if (HTTP_METHODS.contains(operation.getKey())) {
                    routes.add(operation.getKey().toUpperCase() + " " + pathEntry.getKey());
                }
            }
        }
        return routes;
    }
}
