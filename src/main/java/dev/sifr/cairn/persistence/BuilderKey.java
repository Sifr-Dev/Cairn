package dev.sifr.cairn.persistence;

import dev.sifr.cairn.domain.KeyPurpose;
import dev.sifr.cairn.domain.KeyStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/**
 * One registered hybrid public key.
 *
 * <p>Rows are never deleted. Rotation retires the old key (historical signatures
 * stay valid); revocation marks the key compromised (every statement carrying it
 * becomes untrusted). Both transitions are recorded, not inferred.
 */
@Entity
@Table(name = "builder_key", uniqueConstraints = @UniqueConstraint(
        name = "uq_builder_key_key_id", columnNames = {"key_id"}))
public class BuilderKey {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "builder_id", nullable = false, updatable = false)
    private BuilderIdentity builder;

    @Column(name = "key_id", nullable = false, updatable = false, length = 128)
    private String keyId;

    @Column(name = "suite", nullable = false, updatable = false, length = 64)
    private String suite;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, updatable = false, length = 16)
    private KeyPurpose purpose;

    @Column(name = "ed25519_public_key", nullable = false, updatable = false, length = 128)
    private String ed25519PublicKey;

    @Column(name = "ml_dsa_public_key", nullable = false, updatable = false, length = 4096)
    private String mlDsaPublicKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private KeyStatus status;

    @Column(name = "not_before", nullable = false, updatable = false)
    private Instant notBefore;

    @Column(name = "not_after")
    private Instant notAfter;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revocation_reason", length = 500)
    private String revocationReason;

    @Column(name = "supersedes_key_id", updatable = false, length = 128)
    private String supersedesKeyId;

    @Column(name = "created_by", nullable = false, updatable = false, length = 128)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected BuilderKey() {
        // for JPA
    }

    public BuilderKey(UUID id, BuilderIdentity builder, String keyId, String suite, KeyPurpose purpose,
                      String ed25519PublicKey, String mlDsaPublicKey, Instant notBefore, Instant notAfter,
                      String supersedesKeyId, String createdBy, Instant createdAt) {
        this.id = id;
        this.builder = builder;
        this.keyId = keyId;
        this.suite = suite;
        this.purpose = purpose;
        this.ed25519PublicKey = ed25519PublicKey;
        this.mlDsaPublicKey = mlDsaPublicKey;
        this.status = KeyStatus.ACTIVE;
        this.notBefore = notBefore;
        this.notAfter = notAfter;
        this.supersedesKeyId = supersedesKeyId;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public void retire(Instant at) {
        if (status == KeyStatus.ACTIVE) {
            this.status = KeyStatus.RETIRED;
            this.notAfter = at;
        }
    }

    public void revoke(String reason, Instant at) {
        this.status = KeyStatus.REVOKED;
        this.revokedAt = at;
        this.revocationReason = reason;
    }

    public UUID getId() {
        return id;
    }

    public BuilderIdentity getBuilder() {
        return builder;
    }

    public String getKeyId() {
        return keyId;
    }

    public String getSuite() {
        return suite;
    }

    public KeyPurpose getPurpose() {
        return purpose;
    }

    public String getEd25519PublicKey() {
        return ed25519PublicKey;
    }

    public String getMlDsaPublicKey() {
        return mlDsaPublicKey;
    }

    public KeyStatus getStatus() {
        return status;
    }

    public Instant getNotBefore() {
        return notBefore;
    }

    public Instant getNotAfter() {
        return notAfter;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public String getRevocationReason() {
        return revocationReason;
    }

    public String getSupersedesKeyId() {
        return supersedesKeyId;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
