package dev.sifr.cairn.persistence;

import dev.sifr.cairn.domain.CairnStatus;
import dev.sifr.cairn.domain.CheckpointState;
import dev.sifr.cairn.domain.SignatureState;
import dev.sifr.cairn.domain.TrustState;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/**
 * Aggregate root of the registry.
 *
 * <p>The committed header fields (subject, digest and media type) are written once and
 * are hashed into the genesis link. The description is write-once at the mapping level
 * but is not part of the genesis pre-image. Only the head pointer, verification outcome
 * and revocation state are mutable.
 *
 * <p>{@code version} is used both for JPA optimistic locking and as the source of
 * the resource ETag, so a conditional request and a lost-update check share one
 * counter.
 */
@Entity
@Table(name = "cairn", uniqueConstraints = @UniqueConstraint(
        name = "uq_cairn_subject_digest", columnNames = {"subject", "subject_digest"}))
public class Cairn {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "subject", nullable = false, updatable = false, length = 512)
    private String subject;

    @Column(name = "subject_digest", nullable = false, updatable = false, length = 128)
    private String subjectDigest;

    @Column(name = "media_type", nullable = false, updatable = false, length = 128)
    private String mediaType;

    @Column(name = "description", updatable = false, length = 2000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private CairnStatus status;

    @Column(name = "genesis_hash", nullable = false, updatable = false, length = 64)
    private String genesisHash;

    @Column(name = "head_hash", nullable = false, length = 64)
    private String headHash;

    @Column(name = "attestation_count", nullable = false)
    private int attestationCount;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_by", nullable = false, updatable = false, length = 128)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "last_verified_at")
    private Instant lastVerifiedAt;

    @Column(name = "last_verified_by", length = 128)
    private String lastVerifiedBy;

    @Column(name = "revocation_reason", length = 500)
    private String revocationReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "signature_state", nullable = false, length = 32)
    private SignatureState signatureState;

    @Enumerated(EnumType.STRING)
    @Column(name = "trust_state", nullable = false, length = 32)
    private TrustState trustState;

    @Enumerated(EnumType.STRING)
    @Column(name = "checkpoint_state", nullable = false, length = 32)
    private CheckpointState checkpointState;

    @Column(name = "last_checkpoint_sequence", nullable = false)
    private long lastCheckpointSequence;

    protected Cairn() {
        // for JPA
    }

    public Cairn(UUID id, String subject, String subjectDigest, String mediaType, String description,
                 String genesisHash, String createdBy, Instant now) {
        this.id = id;
        this.subject = subject;
        this.subjectDigest = subjectDigest;
        this.mediaType = mediaType;
        this.description = description;
        this.genesisHash = genesisHash;
        this.headHash = genesisHash;
        this.attestationCount = 0;
        this.status = CairnStatus.UNVERIFIED;
        this.signatureState = SignatureState.UNSIGNED;
        this.trustState = TrustState.UNVERIFIED;
        this.checkpointState = CheckpointState.NONE;
        this.lastCheckpointSequence = 0;
        this.createdBy = createdBy;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void append(String entryHash, Instant now) {
        this.headHash = entryHash;
        this.attestationCount++;
        this.updatedAt = now;
    }

    public void recordVerification(CairnStatus outcome, String verifier, Instant now) {
        this.status = outcome;
        this.lastVerifiedAt = now;
        this.lastVerifiedBy = verifier;
        this.updatedAt = now;
    }

    public void recordVerification(CairnStatus outcome, SignatureState signatures, TrustState trust,
                                   CheckpointState checkpoint, long checkpointSequence, String verifier, Instant now) {
        this.status = outcome;
        this.signatureState = signatures;
        this.trustState = trust;
        this.checkpointState = checkpoint;
        this.lastCheckpointSequence = checkpointSequence;
        this.lastVerifiedAt = now;
        this.lastVerifiedBy = verifier;
        this.updatedAt = now;
    }

    /** A submitted checkpoint is a state change, so the ETag advances. */
    public void recordCheckpoint(long checkpointSequence, Instant now) {
        this.lastCheckpointSequence = checkpointSequence;
        this.updatedAt = now;
    }

    public void revoke(String reason, Instant now) {
        this.status = CairnStatus.REVOKED;
        this.revocationReason = reason;
        this.updatedAt = now;
    }

    public boolean acceptsAttestations() {
        return status == CairnStatus.UNVERIFIED || status == CairnStatus.CHAIN_INTACT
                || status == CairnStatus.TRUSTED;
    }

    public UUID getId() {
        return id;
    }

    public String getSubject() {
        return subject;
    }

    public String getSubjectDigest() {
        return subjectDigest;
    }

    public String getMediaType() {
        return mediaType;
    }

    public String getDescription() {
        return description;
    }

    public CairnStatus getStatus() {
        return status;
    }

    public String getGenesisHash() {
        return genesisHash;
    }

    public String getHeadHash() {
        return headHash;
    }

    public int getAttestationCount() {
        return attestationCount;
    }

    public long getVersion() {
        return version;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getLastVerifiedAt() {
        return lastVerifiedAt;
    }

    public String getLastVerifiedBy() {
        return lastVerifiedBy;
    }

    public String getRevocationReason() {
        return revocationReason;
    }

    public SignatureState getSignatureState() {
        return signatureState;
    }

    public TrustState getTrustState() {
        return trustState;
    }

    public CheckpointState getCheckpointState() {
        return checkpointState;
    }

    public long getLastCheckpointSequence() {
        return lastCheckpointSequence;
    }
}
