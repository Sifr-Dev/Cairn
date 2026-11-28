package dev.sifr.cairn.api;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Runs on its own context with a two-request budget so the limiter can be observed
 * without generating traffic. Buckets are keyed by principal, so each test uses a
 * distinct subject: the limiter intentionally keeps no per-test reset hook.
 */
@SpringBootTest(properties = {
        "cairn.rate-limit.requests-per-minute=2",
        "cairn.rate-limit.burst=2"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RateLimitTest {

    @Autowired
    private MockMvc mvc;

    private static RequestPostProcessor reader(String subject) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_READER"))
                .jwt(token -> token.subject(subject));
    }

    @Test
    void thirdRequestInWindowIsRejectedWithRetryAfter() throws Exception {
        RequestPostProcessor principal = reader("budget-reader");
        mvc.perform(get("/api/v1/cairns").with(principal)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/cairns").with(principal)).andExpect(status().isOk());

        mvc.perform(get("/api/v1/cairns").with(principal))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().exists("Retry-After"))
                .andExpect(header().string("X-RateLimit-Limit", "2"))
                .andExpect(header().string("X-RateLimit-Remaining", "0"))
                .andExpect(jsonPath("$.title").value("Too Many Requests"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void actuatorEndpointsAreNotRateLimited() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        }
    }

    @Test
    void separatePrincipalsHaveSeparateBuckets() throws Exception {
        RequestPostProcessor exhausted = reader("exhausted-reader");
        mvc.perform(get("/api/v1/cairns").with(exhausted)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/cairns").with(exhausted)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/cairns").with(exhausted)).andExpect(status().isTooManyRequests());

        mvc.perform(get("/api/v1/cairns").with(reader("fresh-reader"))).andExpect(status().isOk());
    }
}
