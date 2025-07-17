package dev.sifr.cairn.api.dto;

import dev.sifr.cairn.domain.AttestationKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * New evidence for a cairn. The predicate is an arbitrary JSON object; the service
 * canonicalises it before hashing, so semantically equal documents chain
 * identically regardless of client key order.
 */
public record AppendAttestationRequest(
        @NotNull AttestationKind kind,

        @NotBlank
        @Size(max = 256)
        String builder,

        @NotNull JsonNode predicate,

        @Size(max = 16)
        List<@Valid SignatureRequest> signatures,

        @Size(max = 2000)
        String note) {
}
