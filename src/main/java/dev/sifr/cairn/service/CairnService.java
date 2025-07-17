package dev.sifr.cairn.service;

import dev.sifr.cairn.domain.AttestationKind;
import dev.sifr.cairn.domain.CairnStatus;
import dev.sifr.cairn.domain.CanonicalJson;
import dev.sifr.cairn.domain.ChainEntry;
import dev.sifr.cairn.domain.ChainHasher;
import dev.sifr.cairn.domain.ChainHeader;
import dev.sifr.cairn.domain.ChainVerifier;
import dev.sifr.cairn.domain.ETags;
import dev.sifr.cairn.domain.Signature;
import dev.sifr.cairn.domain.VerificationReport;
import dev.sifr.cairn.observability.CairnMetrics;
import dev.sifr.cairn.persistence.Attestation;
import dev.sifr.cairn.persistence.AttestationRepository;
import dev.sifr.cairn.persistence.Cairn;
import dev.sifr.cairn.persistence.CairnRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * Registry use cases. Every mutating method is a single transaction; the chain
 * append and the head-pointer update commit together or not at all.
 */
@Service
public class CairnService {

    /** Maximum canonical size of a predicate document. */
    public static final int MAX_PAYLOAD_BYTES = 64 * 1024;
    /** Maximum length of a stored note. */
    public static final int MAX_NOTE_LENGTH = 2000;

    private final CairnRepository cairns;
    private final AttestationRepository attestations;
    private final CairnMetrics metrics;
    private final Clock clock;

    public CairnService(CairnRepository cairns, AttestationRepository attestations, CairnMetrics metrics, Clock clock) {
        this.cairns = cairns;
        this.attestations = attestations;
        this.metrics = metrics;
        this.clock = clock;
    }

    @Transactional
    public Cairn create(CreateCairnCommand command, String actor) {
        if (cairns.existsBySubjectAndSubjectDigest(command.subject(), command.subjectDigest())) {
            throw new DuplicateCairnException(command.subject(), command.subjectDigest());
        }
        Instant now = clock.instant();
        UUID id = UUID.randomUUID();
        String genesis = ChainHasher.genesisHash(id, command.subject(), command.subjectDigest(), command.mediaType());
        Cairn cairn = new Cairn(id, command.subject(), command.subjectDigest(), command.mediaType(),
                command.description(), genesis, actor, now);
        try {
            cairn = cairns.saveAndFlush(cairn);
        } catch (DataIntegrityViolationException e) {
            // Concurrent create won the unique constraint race.
            throw new DuplicateCairnException(command.subject(), command.subjectDigest());
        }
        metrics.cairnCreated();
        return cairn;
    }

    @Transactional(readOnly = true)
    public Cairn require(UUID id) {
        return cairns.findById(id).orElseThrow(() -> new CairnNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public List<Attestation> chain(UUID cairnId) {
        require(cairnId);
        return attestations.findAllByCairnIdOrderBySequenceAsc(cairnId);
    }

    @Transactional(readOnly = true)
    public Page<Attestation> attestations(UUID cairnId, Pageable pageable) {
        require(cairnId);
        return attestations.findAllByCairnId(cairnId, pageable);
    }

    @Transactional(readOnly = true)
    public Page<Cairn> search(String subject, String digest, CairnStatus status, Pageable pageable) {
        return cairns.findAll(CairnRepository.matching(subject, digest, status), pageable);
    }

    /**
     * Appends one link. {@code expectedVersion} comes from If-Match: a stale value
     * is rejected before any work is done, and the database {@code @Version}
     * column closes the race between the check and the commit.
     */
    @Transactional
    public Attestation append(UUID cairnId, AppendAttestationCommand command, long expectedVersion, String actor) {
        Cairn cairn = require(cairnId);
        if (cairn.getVersion() != expectedVersion) {
            throw new PreconditionFailedException(ETags.of(cairn.getVersion()));
        }
        if (!cairn.acceptsAttestations()) {
            throw new InvalidStateException("cairn " + cairnId + " is " + cairn.getStatus()
                    + " and no longer accepts attestations");
        }
        if (command.predicate() == null || !command.predicate().isObject()) {
            throw new IllegalArgumentException("predicate must be a JSON object");
        }
        if (command.note() != null && command.note().length() > MAX_NOTE_LENGTH) {
            throw new IllegalArgumentException("note must be at most " + MAX_NOTE_LENGTH + " characters");
        }

        String payloadJson = CanonicalJson.write(command.predicate());
        int payloadBytes = payloadJson.getBytes(StandardCharsets.UTF_8).length;
        if (payloadBytes > MAX_PAYLOAD_BYTES) {
            throw new PayloadTooLargeException(payloadBytes, MAX_PAYLOAD_BYTES);
        }
        String signaturesJson = Signature.toCanonicalJson(command.signatures());
        String payloadDigest = ChainHasher.sha256Hex(payloadJson);
        long sequence = cairn.getAttestationCount() + 1L;
        String prevHash = cairn.getHeadHash();
        String entryHash = ChainHasher.entryHash(
                cairn.getId().toString(),
                sequence,
                command.kind().name(),
                command.builder(),
                payloadDigest,
                signaturesJson,
                command.note(),
                prevHash);

        Instant now = clock.instant();
        Attestation attestation = new Attestation(UUID.randomUUID(), cairn, sequence, command.kind(),
                command.builder(), payloadJson, payloadDigest, signaturesJson, command.signatures().size(),
                command.note(), prevHash, entryHash, actor, now);
        attestations.saveAndFlush(attestation);
        cairn.append(entryHash, now);
        cairns.saveAndFlush(cairn);
        metrics.attestationAppended();
        return attestation;
    }

    /** Recomputes the chain, records the outcome and returns the full report. */
    @Transactional
    public VerificationReport verify(UUID cairnId, String actor) {
        Cairn cairn = require(cairnId);
        List<ChainEntry> entries = attestations.findAllByCairnIdOrderBySequenceAsc(cairnId).stream()
                .map(CairnService::toEntry)
                .toList();
        ChainHeader header = new ChainHeader(cairn.getId(), cairn.getSubject(), cairn.getSubjectDigest(),
                cairn.getMediaType(), cairn.getGenesisHash(), cairn.getHeadHash(), cairn.getAttestationCount());

        VerificationReport report = metrics.timeVerification(() -> ChainVerifier.verify(header, entries));

        if (cairn.getStatus() != CairnStatus.REVOKED) {
            CairnStatus next = switch (report.outcome()) {
                case VALID -> CairnStatus.VERIFIED;
                case INVALID -> CairnStatus.FAILED;
                case EMPTY -> CairnStatus.UNVERIFIED;
            };
            cairn.recordVerification(next, actor, clock.instant());
        } else {
            cairn.recordVerification(CairnStatus.REVOKED, actor, clock.instant());
        }
        cairns.saveAndFlush(cairn);
        return report;
    }

    @Transactional
    public Cairn revoke(UUID cairnId, String reason, String actor) {
        Cairn cairn = require(cairnId);
        if (cairn.getStatus() == CairnStatus.REVOKED) {
            throw new InvalidStateException("cairn " + cairnId + " is already revoked");
        }
        cairn.revoke(reason, clock.instant());
        return cairns.saveAndFlush(cairn);
    }

    @Transactional(readOnly = true)
    public long count() {
        return cairns.count();
    }

    @Transactional(readOnly = true)
    public java.util.Map<String, Long> countByStatus() {
        java.util.Map<String, Long> counts = new java.util.LinkedHashMap<>();
        for (CairnStatus status : CairnStatus.values()) {
            counts.put(status.name(), 0L);
        }
        for (Object[] row : cairns.countGroupedByStatus()) {
            counts.put(((CairnStatus) row[0]).name(), (Long) row[1]);
        }
        return counts;
    }

    @Transactional(readOnly = true)
    public long attestationCount() {
        return attestations.count();
    }

    private static ChainEntry toEntry(Attestation attestation) {
        return new ChainEntry(attestation.getSequence(), attestation.getKind().name(), attestation.getBuilder(),
                attestation.getPayloadJson(), attestation.getPayloadDigest(), attestation.getSignaturesJson(),
                attestation.getNote(), attestation.getPrevHash(), attestation.getEntryHash());
    }
}
