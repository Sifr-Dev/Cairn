package dev.sifr.cairn.it;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sifr.cairn.domain.AttestationKind;
import dev.sifr.cairn.domain.CairnVerificationReport;
import dev.sifr.cairn.domain.VerificationReport;
import dev.sifr.cairn.persistence.Cairn;
import dev.sifr.cairn.service.AppendAttestationCommand;
import dev.sifr.cairn.service.CairnService;
import dev.sifr.cairn.service.CreateCairnCommand;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.json.JsonMapper;

/**
 * Integration test against a real PostgreSQL server in a container.
 *
 * <p>Skipped automatically when Docker is unavailable; the same assertions run in
 * CI against both this container and a service-provided PostgreSQL (see
 * {@link PostgresServiceIT}).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@ActiveProfiles("postgres-it")
class PostgresContainerIT {

    private static final String MEDIA = "application/vnd.oci.image.manifest.v1+json";

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))
                    .withDatabaseName("cairn")
                    .withUsername("cairn")
                    .withPassword("cairn");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
    }

    @Autowired
    private CairnService service;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper mapper;

    @BeforeEach
    void reset() {
        jdbc.execute("DELETE FROM cairn_checkpoint");
        jdbc.execute("DELETE FROM attestation");
        jdbc.execute("DELETE FROM cairn");
    }

    @Test
    void flywayCreatesSchemaOnPostgres() {
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'", String.class);
        assertThat(tables).contains("cairn", "attestation", "flyway_schema_history");

        List<String> indexes = jdbc.queryForList(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'public'", String.class);
        assertThat(indexes).contains(
                "uq_cairn_subject_digest",
                "ix_cairn_status",
                "ix_cairn_subject_digest",
                "uq_attestation_cairn_sequence",
                "ix_attestation_cairn_sequence");

        String version = jdbc.queryForObject(
                "SELECT version FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 1", String.class);
        assertThat(version).isEqualTo("1");
    }

    @Test
    void chainRoundTripsAndVerifiesOnPostgres() {
        Cairn cairn = service.create(new CreateCairnCommand(
                "pkg:maven/org.example/app@2.0.0", "sha256:" + "c".repeat(64), MEDIA, "postgres integration"),
                "it-attestor");

        service.append(cairn.getId(), command("{\"step\":1}"), cairn.getVersion(), "it-attestor");
        Cairn reloaded = service.require(cairn.getId());
        service.append(cairn.getId(), command("{\"step\":2}"), reloaded.getVersion(), "it-attestor");

        Cairn after = service.require(cairn.getId());
        assertThat(after.getAttestationCount()).isEqualTo(2);
        assertThat(after.getVersion()).isEqualTo(2);

        CairnVerificationReport report = service.verify(after.getId(), "it-verifier");
        assertThat(report.chain().outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_INTACT);
        assertThat(report.chain().entriesChecked()).isEqualTo(2);
        assertThat(service.require(after.getId()).getStatus())
                .isEqualTo(dev.sifr.cairn.domain.CairnStatus.CHAIN_INTACT);
    }

    @Test
    void directRowTamperingIsDetectedOnPostgres() {
        Cairn cairn = service.create(new CreateCairnCommand(
                "pkg:maven/org.example/app@3.0.0", "sha256:" + "d".repeat(64), MEDIA, null), "it-attestor");
        service.append(cairn.getId(), command("{\"artifact\":\"trusted\"}"), cairn.getVersion(), "it-attestor");

        jdbc.update("UPDATE attestation SET payload_json = ? WHERE cairn_id = ?",
                "{\"artifact\":\"tampered\"}", cairn.getId());

        CairnVerificationReport report = service.verify(cairn.getId(), "it-verifier");
        assertThat(report.chain().outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_BROKEN);
        assertThat(report.chain().failures()).isNotEmpty();
    }

    private AppendAttestationCommand command(String json) {
        return new AppendAttestationCommand(AttestationKind.BUILD, "it-builder", mapper.readTree(json),
                List.of(new dev.sifr.cairn.domain.SignatureEnvelope(2, "it-key", "hybrid-ml-dsa65-ed25519", "c2ln", "c2ln", "c2ln", "hybrid-ml-dsa65-ed25519", null)), "integration");
    }
}
