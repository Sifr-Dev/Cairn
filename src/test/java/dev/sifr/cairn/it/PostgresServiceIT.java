package dev.sifr.cairn.it;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sifr.cairn.domain.CairnVerificationReport;
import dev.sifr.cairn.domain.SignatureState;
import dev.sifr.cairn.domain.VerificationReport;
import dev.sifr.cairn.persistence.Cairn;
import dev.sifr.cairn.service.BuilderService;
import dev.sifr.cairn.service.CairnService;
import dev.sifr.cairn.service.CreateCairnCommand;
import dev.sifr.cairn.support.HybridRegistryFixture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs against a PostgreSQL server supplied by the environment, which is how CI
 * exercises a real database without depending on Docker-in-CI. Locally it is
 * skipped unless {@code CAIRN_IT_PG_URL} is set.
 */
@EnabledIfEnvironmentVariable(named = "CAIRN_IT_PG_URL", matches = ".+")
@SpringBootTest
@ActiveProfiles("postgres-it")
class PostgresServiceIT {

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("CAIRN_IT_PG_URL"));
        registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("CAIRN_IT_PG_USER", "cairn"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("CAIRN_IT_PG_PASSWORD", "cairn"));
    }

    @Autowired
    private CairnService service;

    @Autowired
    private BuilderService builders;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper mapper;

    @Test
    void serviceOperatesAgainstProvidedPostgres() throws Exception {
        String digest = "sha256:" + "e".repeat(64);
        HybridRegistryFixture fixture = HybridRegistryFixture.register(builders, "ci-builder", "ci-attestor");
        Cairn cairn = service.create(new CreateCairnCommand(
                "pkg:maven/org.example/ci-app@1.0.0", digest, "application/vnd.oci.image.manifest.v1+json", null),
                "ci-attestor");

        service.append(cairn.getId(), fixture.append(cairn.getId(), mapper, "{\"ci\":true}", "from ci"),
                cairn.getVersion(), "ci-attestor");

        CairnVerificationReport report = service.verify(cairn.getId(), "ci-verifier");
        assertThat(report.chain().outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_INTACT);
        assertThat(report.chain().entriesChecked()).isEqualTo(1);
        assertThat(report.trust().signatureState()).isEqualTo(SignatureState.SIGNATURE_VERIFIED);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cairn WHERE subject_digest = ?", Long.class, digest))
                .isEqualTo(1);
    }
}
