package dev.sifr.cairn.persistence;

import dev.sifr.cairn.domain.AttestationKind;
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
import java.time.Instant;
import java.util.UUID;

/**
 * One append-only link in a cairn's chain.
 *
 * <p>{@code payloadJson} stores the exact canonical bytes that were hashed, not a
 * re-serialisable object: rewriting whitespace or reordering keys is itself a
 * detectable modification. There is no update path in the service and the
 * repository is only used for inserts.
 */
@Entity
@Table(name = "attestation", uniqueConstraints = @UniqueConstraint(
        name = "uq_attestation_cairn_sequence", columnNames = {"cairn_id", "seq_no"}))
public class Attestation {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cairn_id", nullable = false, updatable = false)
    private Cairn cairn;

    @Column(name = "seq_no", nullable = false, updatable = false)
    private long sequence;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, updatable = false, length = 24)
    private AttestationKind kind;

    @Column(name = "builder", nullable = false, updatable = false, length = 256)
    private String builder;

    @Column(name = "payload_json", nullable = false, updatable = false, length = 65535)
    private String payloadJson;

    @Column(name = "payload_digest", nullable = false, updatable = false, length = 64)
    private String payloadDigest;

    @Column(name = "signatures_json", nullable = false, updatable = false, length = 65535)
    private String signaturesJson;

    @Column(name = "signature_count", nullable = false, updatable = false)
    private int signatureCount;

    @Column(name = "note", updatable = false, length = 2000)
    private String note;

    @Column(name = "prev_hash", nullable = false, updatable = false, length = 64)
    private String prevHash;

    @Column(name = "entry_hash", nullable = false, updatable = false, length = 64)
    private String entryHash;

    @Column(name = "created_by", nullable = false, updatable = false, length = 128)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Attestation() {
        // for JPA
    }

    public Attestation(UUID id, Cairn cairn, long sequence, AttestationKind kind, String builder,
                       String payloadJson, String payloadDigest, String signaturesJson, int signatureCount,
                       String note, String prevHash, String entryHash, String createdBy, Instant createdAt) {
        this.id = id;
        this.cairn = cairn;
        this.sequence = sequence;
        this.kind = kind;
        this.builder = builder;
        this.payloadJson = payloadJson;
        this.payloadDigest = payloadDigest;
        this.signaturesJson = signaturesJson;
        this.signatureCount = signatureCount;
        this.note = note;
        this.prevHash = prevHash;
        this.entryHash = entryHash;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public Cairn getCairn() {
        return cairn;
    }

    public long getSequence() {
        return sequence;
    }

    public AttestationKind getKind() {
        return kind;
    }

    public String getBuilder() {
        return builder;
    }

    public String getPayloadJson() {
        return payloadJson;
    }

    public String getPayloadDigest() {
        return payloadDigest;
    }

    public String getSignaturesJson() {
        return signaturesJson;
    }

    public int getSignatureCount() {
        return signatureCount;
    }

    public String getNote() {
        return note;
    }

    public String getPrevHash() {
        return prevHash;
    }

    public String getEntryHash() {
        return entryHash;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
