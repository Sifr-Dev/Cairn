package dev.sifr.cairn.service;

import dev.sifr.cairn.domain.AttestationKind;
import dev.sifr.cairn.domain.Signature;
import java.util.List;
import tools.jackson.databind.JsonNode;

public record CreateCairnCommand(String subject, String subjectDigest, String mediaType, String description) {
}
