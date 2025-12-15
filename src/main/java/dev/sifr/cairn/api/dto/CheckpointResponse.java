package dev.sifr.cairn.api.dto;

import dev.sifr.cairn.domain.SignatureSuite;
import dev.sifr.cairn.persistence.CairnCheckpoint;
import java.time.Instant;
import java.util.UUID;

public record CheckpointResponse(
        UUID id,
        long checkpointSequence,
        String headHash,
        int attestationCount,
        String chainVersion,
        SignatureSuite suite,
        String keyId,
        String payloadDigest,
        String canonicalStatement,
        String mlDsaSignature,
        String ed25519Signature,
        String createdBy,
        Instant createdAt) {

    public static CheckpointResponse from(CairnCheckpoint checkpoint) {
        return new CheckpointResponse(checkpoint.getId(), checkpoint.getCheckpointSequence(),
                checkpoint.getHeadHash(), checkpoint.getAttestationCount(), checkpoint.getChainVersion(),
                SignatureSuite.fromWire(checkpoint.getSuite()).orElseThrow(), checkpoint.getKeyId(),
                checkpoint.getPayloadDigest(), checkpoint.getCanonicalStatement(),
                checkpoint.getMlDsaSignature(), checkpoint.getEd25519Signature(),
                checkpoint.getCreatedBy(), checkpoint.getCreatedAt());
    }
}
