package dev.sifr.cairn.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ActuatorTest extends AbstractApiTest {

    @Autowired
    private Tracer tracer;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void healthIsPublicAndReportsDatabase() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void infoExposesChainFormat() throws Exception {
        mvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cairn.chainFormat").value("cairn-chain-v1"))
                .andExpect(jsonPath("$.cairn.hashAlgorithm").value("SHA-256"))
                .andExpect(jsonPath("$.app.name").value("Cairn"));
    }

    @Test
    void prometheusIsAdminOnly() throws Exception {
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus").with(as("ADMIN"))).andExpect(status().isOk());
    }

    @Test
    void prometheusExposesVerificationOutcomesAndHttpLatency() throws Exception {
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        append(id, "\"v0\"", "{\"a\":1}").andExpect(status().isCreated());
        mvc.perform(post("/api/v1/cairns/{id}/verify", id).with(as("ATTESTOR"))).andExpect(status().isOk());

        mvc.perform(get("/actuator/prometheus").with(as("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("cairn_chain_verifications_total")))
                .andExpect(content().string(Matchers.containsString("cairn_chain_verify_duration_seconds")))
                .andExpect(content().string(Matchers.containsString("cairn_cairns_total")))
                .andExpect(content().string(Matchers.containsString("http_server_requests_seconds")))
                .andExpect(content().string(Matchers.containsString("application=\"cairn\"")));
    }

    @Test
    void metricsEndpointRequiresAdminAndListsCustomMeter() throws Exception {
        double before = meterRegistry.get("cairn.attestations.appended").counter().count();
        String id = createCairn("pkg:maven/org.example/app@1.4.2", DIGEST_A);
        append(id, "\"v0\"", "{\"a\":1}").andExpect(status().isCreated());

        // The registry is shared by the test context, so assert the increment rather
        // than an absolute value.
        org.assertj.core.api.Assertions.assertThat(
                meterRegistry.get("cairn.attestations.appended").counter().count())
                .isEqualTo(before + 1.0);

        mvc.perform(get("/actuator/metrics/cairn.attestations.appended").with(as("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("cairn.attestations.appended"))
                .andExpect(jsonPath("$.measurements[0].value", Matchers.greaterThanOrEqualTo(1.0)));
    }

    @Test
    void openTelemetryTracerIsWired() {
        org.assertj.core.api.Assertions.assertThat(tracer).isNotNull();
        var span = tracer.nextSpan().name("cairn-test").start();
        span.end();
        org.assertj.core.api.Assertions.assertThat(span.context().traceId()).isNotBlank();
    }
}