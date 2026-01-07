package dev.sifr.cairn.api.dto;

import dev.sifr.cairn.domain.AttestationKind;
import java.time.Instant;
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
        Instant createdAt) {
}
