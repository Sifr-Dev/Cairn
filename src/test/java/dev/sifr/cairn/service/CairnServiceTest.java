package dev.sifr.cairn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sifr.cairn.domain.AttestationKind;
import dev.sifr.cairn.domain.CairnStatus;
import dev.sifr.cairn.domain.ChainHasher;
import dev.sifr.cairn.domain.Signature;
import dev.sifr.cairn.domain.SignatureEnvelope;
import dev.sifr.cairn.domain.VerificationReport;
import dev.sifr.cairn.domain.CairnVerificationReport;
import dev.sifr.cairn.persistence.Attestation;
import dev.sifr.cairn.persistence.Cairn;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CairnServiceTest {

    private static final String MEDIA = "application/vnd.oci.image.manifest.v1+json";
    private static final String DIGEST = "sha256:" + "a".repeat(64);

    @Autowired
    private CairnService service;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper mapper;

    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void reset() {
        jdbc.execute("DELETE FROM cairn_checkpoint");
        jdbc.execute("DELETE FROM attestation");
        jdbc.execute("DELETE FROM cairn");
    }

    private Cairn create() {
        return service.create(new CreateCairnCommand("pkg:maven/org.example/app@1.0.0", DIGEST, MEDIA, "desc"),
                "test-attestor");
    }

    private AppendAttestationCommand command(String json) {
        return new AppendAttestationCommand(AttestationKind.BUILD, "builder-1", mapper.readTree(json),
                List.of(SignatureEnvelope.legacy(new Signature("key-1", "ed25519", "c2ln"))), "note");
    }

    @Test
    void createInitialisesGenesisChain() {
        Cairn cairn = create();

        assertThat(cairn.getStatus()).isEqualTo(CairnStatus.UNVERIFIED);
        assertThat(cairn.getVersion()).isZero();
        assertThat(cairn.getAttestationCount()).isZero();
        assertThat(cairn.getHeadHash()).isEqualTo(cairn.getGenesisHash());
        assertThat(cairn.getGenesisHash()).isEqualTo(
                ChainHasher.genesisHash(cairn.getId(), cairn.getSubject(), DIGEST, MEDIA));
        assertThat(cairn.getCreatedBy()).isEqualTo("test-attestor");
    }

    @Test
    void duplicateCairnIsRejected() {
        create();
        assertThatThrownBy(this::create).isInstanceOf(DuplicateCairnException.class);
    }

    @Test
    void appendLinksToPreviousHashAndIncrementsVersion() {
        Cairn cairn = create();
        String genesis = cairn.getGenesisHash();

        Attestation first = service.append(cairn.getId(), command("{\"z\":1,\"a\":2}"), cairn.getVersion(), "attestor");
        assertThat(first.getSequence()).isEqualTo(1);
        assertThat(first.getPrevHash()).isEqualTo(genesis);
        assertThat(first.getPayloadJson()).isEqualTo("{\"a\":2,\"z\":1}");
        assertThat(first.getPayloadDigest()).isEqualTo(ChainHasher.sha256Hex("{\"a\":2,\"z\":1}"));
        assertThat(first.getEntryHash()).isEqualTo(ChainHasher.entryHash(cairn.getId().toString(), 1, "BUILD",
                "builder-1", first.getPayloadDigest(), first.getSignaturesJson(), "note", genesis));

        Cairn reloaded = service.require(cairn.getId());
        assertThat(reloaded.getAttestationCount()).isEqualTo(1);
        assertThat(reloaded.getHeadHash()).isEqualTo(first.getEntryHash());
        assertThat(reloaded.getVersion()).isEqualTo(1);

        Attestation second = service.append(cairn.getId(), command("{\"b\":3}"), reloaded.getVersion(), "attestor");
        assertThat(second.getPrevHash()).isEqualTo(first.getEntryHash());
        assertThat(second.getSequence()).isEqualTo(2);
    }

    @Test
    void staleExpectedVersionIsRejected() {
        Cairn cairn = create();
        service.append(cairn.getId(), command("{\"a\":1}"), 0, "attestor");

        assertThatThrownBy(() -> service.append(cairn.getId(), command("{\"a\":2}"), 0, "attestor"))
                .isInstanceOf(PreconditionFailedException.class)
                .hasMessageContaining("If-Match");
    }

    @Test
    void revokedCairnRejectsAttestations() {
        Cairn cairn = create();
        service.revoke(cairn.getId(), "withdrawn", "admin");

        assertThatThrownBy(() -> service.append(cairn.getId(), command("{\"a\":1}"), 1, "attestor"))
                .isInstanceOf(InvalidStateException.class);
    }

    @Test
    void nonObjectPredicateIsRejected() {
        Cairn cairn = create();
        AppendAttestationCommand array = new AppendAttestationCommand(AttestationKind.BUILD, "b",
                mapper.readTree("[1,2,3]"), List.of(), null);

        assertThatThrownBy(() -> service.append(cairn.getId(), array, 0, "attestor"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void oversizedPredicateIsRejected() {
        Cairn cairn = create();
        String big = "{\"blob\":\"" + "x".repeat(CairnService.MAX_PAYLOAD_BYTES + 100) + "\"}";
        AppendAttestationCommand command = new AppendAttestationCommand(AttestationKind.BUILD, "b",
                mapper.readTree(big), List.of(), null);

        assertThatThrownBy(() -> service.append(cairn.getId(), command, 0, "attestor"))
                .isInstanceOf(PayloadTooLargeException.class);
    }

    @Test
    void verifyMarksCairnChainIntactAndRecordsVerifier() {
        Cairn cairn = create();
        service.append(cairn.getId(), command("{\"a\":1}"), 0, "attestor");

        CairnVerificationReport report = service.verify(cairn.getId(), "auditor");

        assertThat(report.chain().outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_INTACT);
        assertThat(report.chain().failures()).isEmpty();
        assertThat(report.chain().entriesChecked()).isEqualTo(1);
        Cairn reloaded = service.require(cairn.getId());
        assertThat(reloaded.getStatus()).isEqualTo(CairnStatus.CHAIN_INTACT);
        assertThat(reloaded.getLastVerifiedBy()).isEqualTo("auditor");
        assertThat(reloaded.getLastVerifiedAt()).isNotNull();
    }

    @Test
    void verifyEmptyChainStaysUnverified() {
        Cairn cairn = create();

        CairnVerificationReport report = service.verify(cairn.getId(), "auditor");

        assertThat(report.chain().outcome()).isEqualTo(VerificationReport.Outcome.EMPTY);
        assertThat(service.require(cairn.getId()).getStatus()).isEqualTo(CairnStatus.UNVERIFIED);
    }

    @Test
    void verifyDetectsDirectPayloadTampering() {
        Cairn cairn = create();
        service.append(cairn.getId(), command("{\"artifact\":\"trusted\"}"), 0, "attestor");

        jdbc.update("UPDATE attestation SET payload_json = ? WHERE cairn_id = ?",
                "{\"artifact\":\"tampered\"}", cairn.getId());
        entityManager.clear();

        CairnVerificationReport report = service.verify(cairn.getId(), "auditor");

        assertThat(report.chain().outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_BROKEN);
        assertThat(report.chain().failures()).extracting(dev.sifr.cairn.domain.ChainFailure::code)
                .contains(dev.sifr.cairn.domain.ChainFailure.FailureCode.PAYLOAD_DIGEST_MISMATCH);
        assertThat(service.require(cairn.getId()).getStatus()).isEqualTo(CairnStatus.FAILED);
    }

    @Test
    void revokeIsTerminalAndVerificationKeepsRevokedStatus() {
        Cairn cairn = create();
        service.append(cairn.getId(), command("{\"a\":1}"), 0, "attestor");

        Cairn revoked = service.revoke(cairn.getId(), "producer retracted", "admin");
        assertThat(revoked.getStatus()).isEqualTo(CairnStatus.REVOKED);
        assertThat(revoked.getRevocationReason()).isEqualTo("producer retracted");

        CairnVerificationReport report = service.verify(cairn.getId(), "auditor");
        assertThat(report.chain().outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_INTACT);
        assertThat(service.require(cairn.getId()).getStatus()).isEqualTo(CairnStatus.REVOKED);

        assertThatThrownBy(() -> service.revoke(cairn.getId(), "again", "admin"))
                .isInstanceOf(InvalidStateException.class);
    }

    @Test
    void searchCombinesFilters() {
        Cairn first = create();
        service.append(first.getId(), command("{\"a\":1}"), 0, "attestor");
        service.verify(first.getId(), "auditor");
        service.create(new CreateCairnCommand("pkg:maven/org.example/other@2.0.0",
                "sha256:" + "b".repeat(64), MEDIA, null), "test-attestor");

        assertThat(service.search(null, null, CairnStatus.CHAIN_INTACT, PageRequest.of(0, 10)).getTotalElements())
                .isEqualTo(1);
        assertThat(service.search(null, null, null, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(2);
        assertThat(service.search(null, DIGEST, null, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(1);
        assertThat(service.search("missing", null, null, PageRequest.of(0, 10)).getTotalElements()).isZero();
    }

    @Test
    void attestationCountsFeedAdminStats() {
        Cairn cairn = create();
        service.append(cairn.getId(), command("{\"a\":1}"), 0, "attestor");
        service.append(cairn.getId(), command("{\"a\":2}"), 1, "attestor");

        assertThat(service.count()).isEqualTo(1);
        assertThat(service.attestationCount()).isEqualTo(2);
        assertThat(service.countByStatus()).containsEntry("UNVERIFIED", 1L).containsEntry("CHAIN_INTACT", 0L);
    }

    @Test
    void chainIsReturnedInSequenceOrder() {
        Cairn cairn = create();
        service.append(cairn.getId(), command("{\"a\":1}"), 0, "attestor");
        service.append(cairn.getId(), command("{\"a\":2}"), 1, "attestor");
        service.append(cairn.getId(), command("{\"a\":3}"), 2, "attestor");

        assertThat(service.chain(cairn.getId())).extracting(Attestation::getSequence).containsExactly(1L, 2L, 3L);
        assertThat(service.attestations(cairn.getId(), PageRequest.of(0, 2)).getTotalElements()).isEqualTo(3);
    }

    @Test
    void unknownCairnRaisesNotFound() {
        UUID id = UUID.randomUUID();
        assertThatThrownBy(() -> service.require(id)).isInstanceOf(CairnNotFoundException.class);
        assertThatThrownBy(() -> service.verify(id, "auditor")).isInstanceOf(CairnNotFoundException.class);
        assertThatThrownBy(() -> service.revoke(id, "x", "admin")).isInstanceOf(CairnNotFoundException.class);
    }
}
