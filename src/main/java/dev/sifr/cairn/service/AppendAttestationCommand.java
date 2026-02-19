package dev.sifr.cairn.service;

import dev.sifr.cairn.domain.AttestationKind;
import dev.sifr.cairn.domain.SignatureEnvelope;
import java.util.List;
import tools.jackson.databind.JsonNode;

public record AppendAttestationCommand(
        AttestationKind kind,
        String builder,
        JsonNode predicate,
        List<SignatureEnvelope> signatures,
        String note) {

    public AppendAttestationCommand {
        signatures = signatures == null ? List.of() : List.copyOf(signatures);
    }
}
