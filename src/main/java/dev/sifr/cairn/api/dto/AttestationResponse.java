package dev.sifr.cairn.api.dto;

import dev.sifr.cairn.domain.AttestationKind;
import dev.sifr.cairn.domain.SignatureFailure;
import java.time.Instant;
import java.util.List;
import tools.jackson.databind.JsonNode;

public record AttestationResponse(
        long sequence,
        AttestationKind kind,
        String builder,
        JsonNode predicate,
        String payloadDigest,
        JsonNode signatures,
        int signatureCount,
        String note,
        String prevHash,
        String entryHash,
        String createdBy,
        Instant createdAt,
        String signatureState,
        List<SignatureFailure> signatureFailures) {
}
