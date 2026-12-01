package dev.sifr.cairn.api;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.sifr.cairn.domain.CanonicalJson;
import dev.sifr.cairn.domain.SignatureSuite;
import dev.sifr.cairn.support.HybridTestKeys;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shared setup for HTTP-level tests: a real application context on H2, the full
 * security filter chain, and a database reset between tests so each test owns the
 * registry state it asserts on.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractApiTest {

    protected static final String DIGEST_A = "sha256:" + "a".repeat(64);
    protected static final String DIGEST_B = "sha256:" + "b".repeat(64);
    protected static final String MEDIA_TYPE = "application/vnd.oci.image.manifest.v1+json";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected JsonMapper mapper;

    @BeforeEach
    void resetRegistry() {
        jdbc.execute("DELETE FROM cairn_checkpoint");
        jdbc.execute("DELETE FROM attestation");
        jdbc.execute("DELETE FROM cairn");
    }

    /** Authenticated principal carrying the authorities a real token would yield. */
    protected static RequestPostProcessor as(String role) {
        dev.sifr.cairn.security.Role parsed = dev.sifr.cairn.security.Role.parse(role).orElseThrow();
        var authorities = parsed.implied().stream()
                .map(implied -> new SimpleGrantedAuthority("ROLE_" + implied.name()))
                .toArray(org.springframework.security.core.GrantedAuthority[]::new);
        return jwt()
                .authorities(authorities)
                .jwt(token -> token.subject("test-" + role.toLowerCase(Locale.ROOT)));
    }

    protected JsonNode json(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsString());
    }

    protected String createCairn(String subject, String digest) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/cairns")
                        .with(as("ATTESTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"%s","subjectDigest":"%s","mediaType":"%s","description":"build artifact"}
                                """.formatted(subject, digest, MEDIA_TYPE)))
                .andExpect(status().isCreated())
                .andReturn();
        return json(result).get("id").stringValue();
    }

    protected org.springframework.test.web.servlet.ResultActions append(String cairnId, String ifMatch,
                                                                        String predicateJson) throws Exception {
        String ifMatchHeader = ifMatch == null ? "" : ifMatch;
        var request = post("/api/v1/cairns/{id}/attestations", cairnId)
                .with(as("ATTESTOR"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"kind":"BUILD","builder":"builder-1","predicate":%s,
                         "signatures":[{"keyId":"key-1","algorithm":"ed25519","value":"c2lnbmF0dXJl"}],
                         "note":"built in CI"}
                        """.formatted(predicateJson));
        if (!ifMatchHeader.isEmpty()) {
            request = request.header("If-Match", ifMatchHeader);
        }
        return mvc.perform(request);
    }

    protected String currentETag(String cairnId) throws Exception {
        MvcResult result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/v1/cairns/{id}", cairnId).with(as("READER")))
                .andExpect(status().isOk())
                .andReturn();
        return result.getResponse().getHeader("ETag");
    }

    /** Register a builder and its first BOTH-purpose hybrid key through the public API. */
    protected TestBuilder registerBuilder(String name) throws Exception {
        MvcResult created = mvc.perform(post("/api/v1/builders")
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","displayName":"%s"}
                                """.formatted(name, name)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID builderId = UUID.fromString(json(created).get("id").stringValue());

        HybridTestKeys keys = HybridTestKeys.generate(name + "-key-1");
        Instant notBefore = Instant.parse("2026-01-01T00:00:00Z");
        HybridTestKeys.RegistrationProof proof = keys.registrationProof(builderId, name,
                dev.sifr.cairn.domain.KeyPurpose.BOTH, notBefore, null);

        mvc.perform(post("/api/v1/builders/{id}/keys", builderId)
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"keyId":"%s","suite":"%s","purpose":"BOTH",
                                 "ed25519PublicKey":"%s","mlDsaPublicKey":"%s",
                                 "notBefore":"%s","mlDsaProof":"%s","ed25519Proof":"%s"}
                                """.formatted(keys.keyId(), SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire(),
                                keys.ed25519PublicKey(), keys.mlDsaPublicKey(), notBefore,
                                proof.mlDsaProof(), proof.ed25519Proof())))
                .andExpect(status().isCreated());
        return new TestBuilder(builderId, name, keys);
    }

    /** Append with a real hybrid signature over the canonical predicate. */
    protected org.springframework.test.web.servlet.ResultActions appendSigned(String cairnId, String ifMatch,
                                                                              String predicateJson,
                                                                              TestBuilder builder)
            throws Exception {
        String canonical = CanonicalJson.write(mapper.readTree(predicateJson));
        var envelope = builder.keys().attestationEnvelope(UUID.fromString(cairnId), builder.name(),
                "BUILD", canonical, "built in CI");
        var request = post("/api/v1/cairns/{id}/attestations", cairnId)
                .with(as("ATTESTOR"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"kind":"BUILD","builder":"%s","predicate":%s,
                         "signatures":[{"keyId":"%s","version":2,"suite":"%s","payloadDigest":"%s",
                                        "mlDsa":"%s","ed25519":"%s"}],
                         "note":"built in CI"}
                        """.formatted(builder.name(), canonical, envelope.keyId(), envelope.suite(),
                        envelope.payloadDigest(), envelope.mlDsa(), envelope.ed25519()));
        if (ifMatch != null && !ifMatch.isEmpty()) {
            request = request.header("If-Match", ifMatch);
        }
        return mvc.perform(request);
    }

    /** Register another key for an existing builder and return a handle carrying it. */
    protected TestBuilder addKey(TestBuilder builder, String keyId, dev.sifr.cairn.domain.KeyPurpose purpose)
            throws Exception {
        HybridTestKeys keys = HybridTestKeys.generate(keyId);
        Instant notBefore = Instant.parse("2026-01-01T00:00:00Z");
        HybridTestKeys.RegistrationProof proof = keys.registrationProof(builder.id(), builder.name(),
                purpose, notBefore, null);
        mvc.perform(post("/api/v1/builders/{id}/keys", builder.id())
                        .with(as("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"keyId":"%s","suite":"%s","purpose":"%s",
                                 "ed25519PublicKey":"%s","mlDsaPublicKey":"%s",
                                 "notBefore":"%s","mlDsaProof":"%s","ed25519Proof":"%s"}
                                """.formatted(keys.keyId(), SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire(),
                                purpose, keys.ed25519PublicKey(), keys.mlDsaPublicKey(), notBefore,
                                proof.mlDsaProof(), proof.ed25519Proof())))
                .andExpect(status().isCreated());
        return new TestBuilder(builder.id(), builder.name(), keys);
    }

    protected record TestBuilder(UUID id, String name, HybridTestKeys keys) {
    }
}
