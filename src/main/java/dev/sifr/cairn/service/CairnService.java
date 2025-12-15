package dev.sifr.cairn.service;

import dev.sifr.cairn.config.TrustProperties;
import dev.sifr.cairn.domain.AttestationKind;
import dev.sifr.cairn.domain.CairnStatus;
import dev.sifr.cairn.domain.CairnVerificationReport;
import dev.sifr.cairn.domain.CanonicalJson;
import dev.sifr.cairn.domain.ChainEntry;
import dev.sifr.cairn.domain.ChainHasher;
import dev.sifr.cairn.domain.ChainHeader;
import dev.sifr.cairn.domain.ChainVerifier;
import dev.sifr.cairn.domain.CheckpointDocument;
import dev.sifr.cairn.domain.CheckpointState;
import dev.sifr.cairn.domain.ETags;
import dev.sifr.cairn.domain.HybridSignatureVerifier;
import dev.sifr.cairn.domain.KeyStatus;
import dev.sifr.cairn.domain.SignatureCheck;
import dev.sifr.cairn.domain.SignatureEnvelope;
import dev.sifr.cairn.domain.SignaturePayload;
import dev.sifr.cairn.domain.SignatureState;
import dev.sifr.cairn.domain.TrustReport;
import dev.sifr.cairn.domain.TrustState;
import dev.sifr.cairn.domain.VerificationKey;
import dev.sifr.cairn.domain.VerificationReport;
import dev.sifr.cairn.observability.CairnMetrics;
import dev.sifr.cairn.persistence.Attestation;
import dev.sifr.cairn.persistence.AttestationRepository;
import dev.sifr.cairn.persistence.Cairn;
import dev.sifr.cairn.persistence.CairnCheckpoint;
import dev.sifr.cairn.persistence.CairnCheckpointRepository;
import dev.sifr.cairn.persistence.CairnRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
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
    private final CairnCheckpointRepository checkpoints;
    private final BuilderService builders;
    private final SignatureTrustService trust;
    private final TrustProperties trustProperties;
    private final CairnMetrics metrics;
    private final Clock clock;

    public CairnService(CairnRepository cairns, AttestationRepository attestations,
                        CairnCheckpointRepository checkpoints, BuilderService builders,
                        SignatureTrustService trust, TrustProperties trustProperties,
                        CairnMetrics metrics, Clock clock) {
        this.cairns = cairns;
        this.attestations = attestations;
        this.checkpoints = checkpoints;
        this.builders = builders;
        this.trust = trust;
        this.trustProperties = trustProperties;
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
        Instant now = clock.instant();
        validateAppendSignatures(cairn, command, payloadJson, now);
        String signaturesJson = SignatureEnvelope.toCanonicalJson(command.signatures());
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

        Attestation attestation = new Attestation(UUID.randomUUID(), cairn, sequence, command.kind(),
                command.builder(), payloadJson, payloadDigest, signaturesJson, command.signatures().size(),
                command.note(), prevHash, entryHash, actor, now);
        attestations.saveAndFlush(attestation);
        cairn.append(entryHash, now);
        cairns.saveAndFlush(cairn);
        metrics.attestationAppended();
        return attestation;
    }

    /** Recomputes the chain and the trust layer, records both and returns the full report. */
    @Transactional
    public CairnVerificationReport verify(UUID cairnId, String actor) {
        Cairn cairn = require(cairnId);
        List<Attestation> chain = attestations.findAllByCairnIdOrderBySequenceAsc(cairnId);
        List<ChainEntry> entries = chain.stream().map(CairnService::toEntry).toList();
        ChainHeader header = new ChainHeader(cairn.getId(), cairn.getSubject(), cairn.getSubjectDigest(),
                cairn.getMediaType(), cairn.getGenesisHash(), cairn.getHeadHash(), cairn.getAttestationCount());

        VerificationReport report = metrics.timeVerification(() -> ChainVerifier.verify(header, entries));
        TrustReport trustReport = trust.evaluate(cairn, chain, report.chainIntact());
        Instant now = clock.instant();

        CairnStatus next;
        if (cairn.getStatus() == CairnStatus.REVOKED) {
            next = CairnStatus.REVOKED;
        } else if (report.outcome() == VerificationReport.Outcome.EMPTY) {
            next = CairnStatus.UNVERIFIED;
        } else if (!report.chainIntact() || trustReport.trustState() == TrustState.DISTRUSTED) {
            next = CairnStatus.FAILED;
        } else if (trustReport.trustState() == TrustState.TRUSTED) {
            next = CairnStatus.TRUSTED;
        } else {
            next = CairnStatus.CHAIN_INTACT;
        }
        cairn.recordVerification(next, trustReport.signatureState(), trustReport.trustState(),
                trustReport.checkpointState(), trustReport.checkpoint().sequence(), actor, now);
        cairns.saveAndFlush(cairn);
        return new CairnVerificationReport(report, trustReport);
    }

    /** The canonical document to hand to an external checkpoint signer. */
    @Transactional(readOnly = true)
    public CheckpointDocument checkpointDocument(UUID cairnId) {
        Cairn cairn = require(cairnId);
        long sequence = nextCheckpointSequence(cairnId);
        String statement = SignaturePayload.checkpointStatement(cairn.getId(), sequence,
                cairn.getHeadHash(), cairn.getAttestationCount(), ChainHasher.CHAIN_VERSION);
        String digest = SignaturePayload.checkpointDigestEncoded(cairn.getId(), sequence,
                cairn.getHeadHash(), cairn.getAttestationCount(), ChainHasher.CHAIN_VERSION);
        return new CheckpointDocument(cairn.getId(), sequence, cairn.getHeadHash(),
                cairn.getAttestationCount(), ChainHasher.CHAIN_VERSION,
                dev.sifr.cairn.domain.SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire(), statement, digest);
    }

    /**
     * Verifies and stores an externally produced checkpoint. The head and count are
     * read from the cairn, never from the request: a client cannot checkpoint a head
     * that is not currently stored, and a stale checkpoint is rejected rather than
     * silently accepted.
     */
    @Transactional
    public CairnCheckpoint submitCheckpoint(UUID cairnId, SubmitCheckpointCommand command, String actor) {
        Cairn cairn = require(cairnId);
        long expected = nextCheckpointSequence(cairnId);
        if (command.checkpointSequence() != expected) {
            throw new CheckpointConflictException("expected checkpoint sequence " + expected
                    + " but received " + command.checkpointSequence());
        }
        VerificationKey key = builders.resolve(command.keyId())
                .orElseThrow(() -> new InvalidSignatureException(SignatureCheck.Status.UNKNOWN_KEY,
                        command.keyId(), "no registered key for " + command.keyId()));
        if (key.status() == KeyStatus.REVOKED) {
            throw new InvalidSignatureException(SignatureCheck.Status.REVOKED_KEY, key.keyId(), "key was revoked");
        }
        if (key.status() != KeyStatus.ACTIVE) {
            throw new InvalidSignatureException(SignatureCheck.Status.KEY_RETIRED, key.keyId(),
                    "checkpoint key is " + key.status());
        }
        if (!key.canSignCheckpoints()) {
            throw new InvalidSignatureException(SignatureCheck.Status.WRONG_PURPOSE, key.keyId(),
                    "key purpose is " + key.purpose());
        }
        Instant now = clock.instant();
        if (key.notBefore() != null && now.isBefore(key.notBefore())) {
            throw new InvalidSignatureException(SignatureCheck.Status.KEY_NOT_YET_VALID, key.keyId(), null);
        }
        if (key.notAfter() != null && now.isAfter(key.notAfter())) {
            throw new InvalidSignatureException(SignatureCheck.Status.KEY_EXPIRED, key.keyId(), null);
        }
        String statement = SignaturePayload.checkpointStatement(cairn.getId(), expected,
                cairn.getHeadHash(), cairn.getAttestationCount(), ChainHasher.CHAIN_VERSION);
        byte[] digest = SignaturePayload.checkpointDigest(cairn.getId(), expected,
                cairn.getHeadHash(), cairn.getAttestationCount(), ChainHasher.CHAIN_VERSION);
        SignatureCheck check = HybridSignatureVerifier.verifyCheckpoint(key, digest,
                command.mlDsaSignature(), command.ed25519Signature());
        if (!check.valid()) {
            throw new InvalidSignatureException(check.status(), key.keyId(),
                    "checkpoint signature did not verify");
        }
        CairnCheckpoint checkpoint = new CairnCheckpoint(UUID.randomUUID(), cairn, expected,
                cairn.getHeadHash(), cairn.getAttestationCount(), ChainHasher.CHAIN_VERSION,
                key.suite(), key.keyId(), SignaturePayload.encodeDigest(digest),
                command.mlDsaSignature(), command.ed25519Signature(), statement, actor, now);
        try {
            checkpoints.saveAndFlush(checkpoint);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new CheckpointConflictException("checkpoint sequence " + expected + " is already recorded");
        }
        cairn.recordCheckpoint(expected, now);
        cairns.saveAndFlush(cairn);
        return checkpoint;
    }

    @Transactional(readOnly = true)
    public List<CairnCheckpoint> checkpoints(UUID cairnId) {
        require(cairnId);
        return checkpoints.findAllByCairnIdOrderByCheckpointSequenceAsc(cairnId);
    }

    private long nextCheckpointSequence(UUID cairnId) {
        return checkpoints.findFirstByCairnIdOrderByCheckpointSequenceDesc(cairnId)
                .map(checkpoint -> checkpoint.getCheckpointSequence() + 1)
                .orElse(1L);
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

    private void validateAppendSignatures(Cairn cairn, AppendAttestationCommand command,
                                          String payloadJson, Instant now) {
        List<SignatureEnvelope> signatures = command.signatures();
        if (signatures.isEmpty()) {
            if (trustProperties.strict()) {
                throw new InvalidSignatureException(SignatureCheck.Status.UNSIGNED, null,
                        "strict trust mode requires a hybrid ML-DSA-65 + Ed25519 signature");
            }
            return;
        }
        boolean hybrid = false;
        for (SignatureEnvelope envelope : signatures) {
            if (envelope.isLegacy()) {
                if (trustProperties.strict()) {
                    throw new InvalidSignatureException(SignatureCheck.Status.LEGACY_UNVERIFIED,
                            envelope.keyId(), "strict trust mode rejects legacy v1 signature envelopes");
                }
                continue;
            }
            hybrid = true;
            VerificationKey key = builders.resolve(command.builder(), envelope.keyId())
                    .orElseThrow(() -> new InvalidSignatureException(SignatureCheck.Status.UNKNOWN_KEY,
                            envelope.keyId(), "no registered key for builder " + command.builder()
                                    + " and key " + envelope.keyId()));
            if (key.status() == KeyStatus.REVOKED) {
                throw new InvalidSignatureException(SignatureCheck.Status.REVOKED_KEY,
                        key.keyId(), "key was revoked");
            }
            if (key.status() != KeyStatus.ACTIVE) {
                throw new InvalidSignatureException(SignatureCheck.Status.KEY_RETIRED,
                        key.keyId(), "key is " + key.status() + " and cannot sign new attestations");
            }
            if (!key.canSignAttestations()) {
                throw new InvalidSignatureException(SignatureCheck.Status.WRONG_PURPOSE,
                        key.keyId(), "key purpose is " + key.purpose());
            }
            if (key.notBefore() != null && now.isBefore(key.notBefore())) {
                throw new InvalidSignatureException(SignatureCheck.Status.KEY_NOT_YET_VALID,
                        key.keyId(), null);
            }
            if (key.notAfter() != null && now.isAfter(key.notAfter())) {
                throw new InvalidSignatureException(SignatureCheck.Status.KEY_EXPIRED, key.keyId(), null);
            }
            byte[] digest = SignaturePayload.attestationDigest(cairn.getId(), command.builder(),
                    command.kind().name(), payloadJson, command.note());
            SignatureCheck check = HybridSignatureVerifier.verify(envelope, key, digest);
            if (!check.valid()) {
                throw new InvalidSignatureException(check.status(), envelope.keyId(),
                        "hybrid signature did not verify");
            }
        }
        if (trustProperties.strict() && !hybrid) {
            throw new InvalidSignatureException(SignatureCheck.Status.UNSIGNED, null,
                    "strict trust mode requires at least one hybrid signature");
        }
    }

    private static ChainEntry toEntry(Attestation attestation) {
        return new ChainEntry(attestation.getSequence(), attestation.getKind().name(), attestation.getBuilder(),
                attestation.getPayloadJson(), attestation.getPayloadDigest(), attestation.getSignaturesJson(),
                attestation.getNote(), attestation.getPrevHash(), attestation.getEntryHash());
    }
}
