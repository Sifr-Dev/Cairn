package dev.sifr.cairn.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;

/**
 * An externally signed statement about a cairn head.
 *
 * <p>The checkpoint is append-only. It is the only record that can distinguish a
 * complete, internally consistent re-forge from the chain that existed when an
 * independent signer last saw it. The signature is verified on submission and
 * again on every verification run; the row itself is never updated.
 *
 * <p>This table lives in the same database as the chain. That means an attacker
 * with unrestricted write access can delete checkpoints (which downgrades trust to
 * {@code CHAIN_ONLY}) but cannot forge one without the private key. For a complete
 * protection story, the checkpoint digest must also be pinned outside the database
 * (client, WORM storage, another service); see docs/TRUST.md.
 */
@Entity
@Table(name = "cairn_checkpoint", uniqueConstraints = @UniqueConstraint(
        name = "uq_cairn_checkpoint_sequence", columnNames = {"cairn_id", "checkpoint_sequence"}))
public class CairnCheckpoint {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cairn_id", nullable = false, updatable = false)
    private Cairn cairn;

    @Column(name = "checkpoint_sequence", nullable = false, updatable = false)
    private long checkpointSequence;

    @Column(name = "head_hash", nullable = false, updatable = false, length = 64)
    private String headHash;

    @Column(name = "attestation_count", nullable = false, updatable = false)
    private int attestationCount;

    @Column(name = "chain_version", nullable = false, updatable = false, length = 32)
    private String chainVersion;

    @Column(name = "suite", nullable = false, updatable = false, length = 64)
    private String suite;

    @Column(name = "key_id", nullable = false, updatable = false, length = 128)
    private String keyId;

    @Column(name = "payload_digest", nullable = false, updatable = false, length = 128)
    private String payloadDigest;

    @Column(name = "ml_dsa_signature", nullable = false, updatable = false, length = 8192)
    private String mlDsaSignature;

    @Column(name = "ed25519_signature", nullable = false, updatable = false, length = 512)
    private String ed25519Signature;

    @Column(name = "canonical_statement", nullable = false, updatable = false, length = 4096)
    private String canonicalStatement;

    @Column(name = "created_by", nullable = false, updatable = false, length = 128)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected CairnCheckpoint() {
        // for JPA
    }

    public CairnCheckpoint(UUID id, Cairn cairn, long checkpointSequence, String headHash,
                           int attestationCount, String chainVersion, String suite, String keyId,
                           String payloadDigest, String mlDsaSignature, String ed25519Signature,
                           String canonicalStatement, String createdBy, Instant createdAt) {
        this.id = id;
        this.cairn = cairn;
        this.checkpointSequence = checkpointSequence;
        this.headHash = headHash;
        this.attestationCount = attestationCount;
        this.chainVersion = chainVersion;
        this.suite = suite;
        this.keyId = keyId;
        this.payloadDigest = payloadDigest;
        this.mlDsaSignature = mlDsaSignature;
        this.ed25519Signature = ed25519Signature;
        this.canonicalStatement = canonicalStatement;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public Cairn getCairn() {
        return cairn;
    }

    public long getCheckpointSequence() {
        return checkpointSequence;
    }

    public String getHeadHash() {
        return headHash;
    }

    public int getAttestationCount() {
        return attestationCount;
    }

    public String getChainVersion() {
        return chainVersion;
    }

    public String getSuite() {
        return suite;
    }

    public String getKeyId() {
        return keyId;
    }

    public String getPayloadDigest() {
        return payloadDigest;
    }

    public String getMlDsaSignature() {
        return mlDsaSignature;
    }

    public String getEd25519Signature() {
        return ed25519Signature;
    }

    public String getCanonicalStatement() {
        return canonicalStatement;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
