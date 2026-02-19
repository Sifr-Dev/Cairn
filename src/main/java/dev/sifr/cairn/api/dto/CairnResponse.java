package dev.sifr.cairn.api.dto;

import dev.sifr.cairn.domain.CairnStatus;
import dev.sifr.cairn.domain.CheckpointState;
import dev.sifr.cairn.domain.SignatureState;
import dev.sifr.cairn.domain.TrustState;
import dev.sifr.cairn.persistence.Cairn;
import java.time.Instant;
import java.util.UUID;

public record CairnResponse(
        UUID id,
        String subject,
        String subjectDigest,
        String mediaType,
        String description,
        CairnStatus status,
        SignatureState signatureState,
        TrustState trustState,
        CheckpointState checkpointState,
        long lastCheckpointSequence,
        String genesisHash,
        String headHash,
        int attestationCount,
        long version,
        String createdBy,
        Instant createdAt,
        Instant updatedAt,
        Instant lastVerifiedAt,
        String lastVerifiedBy,
        String revocationReason) {

    public static CairnResponse from(Cairn cairn) {
        return new CairnResponse(
                cairn.getId(),
                cairn.getSubject(),
                cairn.getSubjectDigest(),
                cairn.getMediaType(),
                cairn.getDescription(),
                cairn.getStatus(),
                cairn.getSignatureState(),
                cairn.getTrustState(),
                cairn.getCheckpointState(),
                cairn.getLastCheckpointSequence(),
                cairn.getGenesisHash(),
                cairn.getHeadHash(),
                cairn.getAttestationCount(),
                cairn.getVersion(),
                cairn.getCreatedBy(),
                cairn.getCreatedAt(),
                cairn.getUpdatedAt(),
                cairn.getLastVerifiedAt(),
                cairn.getLastVerifiedBy(),
                cairn.getRevocationReason());
    }
}
