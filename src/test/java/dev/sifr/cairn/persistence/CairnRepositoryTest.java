package dev.sifr.cairn.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sifr.cairn.domain.AttestationKind;
import dev.sifr.cairn.domain.CairnStatus;
import dev.sifr.cairn.domain.ChainHasher;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@ActiveProfiles("test")
class CairnRepositoryTest {

    private static final String MEDIA = "application/vnd.oci.image.manifest.v1+json";

    @Autowired
    private CairnRepository cairns;

    @Autowired
    private AttestationRepository attestations;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void reset() {
        jdbc.execute("DELETE FROM cairn_checkpoint");
        jdbc.execute("DELETE FROM attestation");
        jdbc.execute("DELETE FROM cairn");
    }

    private static Cairn cairn(String subject, String digest) {
        UUID id = UUID.randomUUID();
        return new Cairn(id, subject, digest, MEDIA, "description",
                ChainHasher.genesisHash(id, subject, digest, MEDIA), "tester", Instant.now());
    }

    @Test
    void persistsImmutableHeaderAndAuditColumns() {
        Cairn saved = cairns.saveAndFlush(cairn("pkg:maven/org.example/app@1.0.0", "sha256:" + "a".repeat(64)));

        Cairn loaded = cairns.findById(saved.getId()).orElseThrow();
        assertThat(loaded.getSubject()).isEqualTo("pkg:maven/org.example/app@1.0.0");
        assertThat(loaded.getStatus()).isEqualTo(CairnStatus.UNVERIFIED);
        assertThat(loaded.getCreatedBy()).isEqualTo("tester");
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(loaded.getUpdatedAt()).isNotNull();
        assertThat(loaded.getVersion()).isZero();
        assertThat(loaded.getHeadHash()).isEqualTo(loaded.getGenesisHash());
    }

    @Test
    void subjectAndDigestAreUnique() {
        cairns.saveAndFlush(cairn("pkg:maven/org.example/app@1.0.0", "sha256:" + "a".repeat(64)));
        Cairn duplicate = cairn("pkg:maven/org.example/app@1.0.0", "sha256:" + "a".repeat(64));

        assertThatThrownBy(() -> cairns.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sameDigestMayExistForDifferentSubjects() {
        cairns.saveAndFlush(cairn("pkg:maven/org.example/app@1.0.0", "sha256:" + "a".repeat(64)));
        cairns.saveAndFlush(cairn("oci://registry.example/app@1.0.0", "sha256:" + "a".repeat(64)));

        assertThat(cairns.count()).isEqualTo(2);
        assertThat(cairns.findByDigest("sha256:" + "a".repeat(64), PageRequest.of(0, 10)).getTotalElements())
                .isEqualTo(2);
    }

    @Test
    void versionIncrementsOnStateChange() {
        Cairn saved = cairns.saveAndFlush(cairn("pkg:maven/org.example/app@1.0.0", "sha256:" + "a".repeat(64)));
        saved.append("f".repeat(64), Instant.now());
        Cairn updated = cairns.saveAndFlush(saved);

        assertThat(updated.getVersion()).isEqualTo(1);
        assertThat(updated.getAttestationCount()).isEqualTo(1);
    }

    @Test
    void staleDetachedEntityIsRejectedByOptimisticLocking() {
        Cairn saved = cairns.saveAndFlush(cairn("pkg:maven/org.example/app@1.0.0", "sha256:" + "a".repeat(64)));

        Cairn stale;
        try (EntityManager em = entityManagerFactory.createEntityManager()) {
            stale = em.find(Cairn.class, saved.getId());
            em.detach(stale);
        }

        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.executeWithoutResult(status -> {
            Cairn current = cairns.findById(saved.getId()).orElseThrow();
            current.append("1".repeat(64), Instant.now());
            cairns.saveAndFlush(current);
        });

        assertThatThrownBy(() -> template.executeWithoutResult(status -> {
            stale.append("2".repeat(64), Instant.now());
            cairns.saveAndFlush(stale);
        })).isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    void attestationSequenceIsUniquePerCairn() {
        Cairn cairn = cairns.saveAndFlush(cairn("pkg:maven/org.example/app@1.0.0", "sha256:" + "a".repeat(64)));
        Instant now = Instant.now();

        attestations.saveAndFlush(new Attestation(UUID.randomUUID(), cairn, 1, AttestationKind.BUILD, "builder",
                "{\"a\":1}", ChainHasher.sha256Hex("{\"a\":1}"), "[]", 0, null,
                cairn.getGenesisHash(), "e".repeat(64), "tester", now));

        assertThatThrownBy(() -> attestations.saveAndFlush(new Attestation(UUID.randomUUID(), cairn, 1,
                AttestationKind.SBOM, "builder", "{\"a\":2}", ChainHasher.sha256Hex("{\"a\":2}"), "[]", 0, null,
                cairn.getGenesisHash(), "d".repeat(64), "tester", now)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void specificationFiltersByStatusAndSubject() {
        Cairn verified = cairns.saveAndFlush(cairn("pkg:maven/org.example/app@1.0.0", "sha256:" + "a".repeat(64)));
        verified.append("f".repeat(64), Instant.now());
        verified.recordVerification(CairnStatus.CHAIN_INTACT, "tester", Instant.now());
        cairns.saveAndFlush(verified);
        cairns.saveAndFlush(cairn("pkg:maven/org.example/other@2.0.0", "sha256:" + "b".repeat(64)));

        Page<Cairn> page = cairns.findAll(CairnRepository.matching(null, null, CairnStatus.CHAIN_INTACT),
                PageRequest.of(0, 10));
        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().getFirst().getSubject()).isEqualTo("pkg:maven/org.example/app@1.0.0");

        assertThat(cairns.findAll(CairnRepository.matching("pkg:maven/org.example/other@2.0.0", null, null),
                PageRequest.of(0, 10)).getTotalElements()).isEqualTo(1);

        assertThat(cairns.findAll(CairnRepository.matching(null, "sha256:" + "a".repeat(64), null),
                PageRequest.of(0, 10)).getTotalElements()).isEqualTo(1);
    }

    @Test
    void paginationIsStableAcrossPages() {
        for (int i = 0; i < 5; i++) {
            cairns.saveAndFlush(cairn("pkg:maven/org.example/app-" + i + "@1.0.0",
                    "sha256:" + Integer.toHexString(i).repeat(64)));
        }
        Sort sort = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

        List<UUID> first = cairns.findAll(PageRequest.of(0, 3, sort)).getContent().stream().map(Cairn::getId).toList();
        List<UUID> second = cairns.findAll(PageRequest.of(1, 3, sort)).getContent().stream().map(Cairn::getId).toList();

        assertThat(first).hasSize(3).doesNotContainAnyElementsOf(second);
        assertThat(second).hasSize(2);
    }
}
