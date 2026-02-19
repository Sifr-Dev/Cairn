package dev.sifr.cairn.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * A cairn becomes trusted on verified signatures alone only when an operator turns the
 * checkpoint requirement off. The default, which requires both, is covered by
 * {@link HybridAttestationApiTest#signedAppendIsSignatureVerifiedButNotTrustedWithoutCheckpoint}.
 */
@TestPropertySource(properties = {
        "cairn.trust.mode=STRICT",
        "cairn.trust.require-checkpoint-for-trusted=false"})
class HybridTrustWithoutCheckpointApiTest extends AbstractApiTest {

    @Test
    void verifiedSignaturesAreTrustedWhenACheckpointIsNotRequired() throws Exception {
        String cairn = createCairn("pkg:maven/org.example/nocheckpoint@1.0.0", DIGEST_A);
        TestBuilder builder = registerBuilder("nocheckpoint-builder");

        appendSigned(cairn, "\"v0\"", "{\"a\":1}", builder).andExpect(status().isCreated());

        mvc.perform(post("/api/v1/cairns/{id}/verify", cairn).with(as("ATTESTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkpointState").value("CHECKPOINT_MISSING"))
                .andExpect(jsonPath("$.signatureState").value("SIGNATURE_VERIFIED"))
                .andExpect(jsonPath("$.trustState").value("TRUSTED"))
                .andExpect(jsonPath("$.status").value("TRUSTED"));
    }
}
