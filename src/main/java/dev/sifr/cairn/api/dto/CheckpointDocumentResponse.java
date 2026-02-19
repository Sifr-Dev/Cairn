package dev.sifr.cairn.api.dto;

import dev.sifr.cairn.domain.CheckpointDocument;
import dev.sifr.cairn.domain.SignatureSuite;
import java.util.UUID;

public record CheckpointDocumentResponse(
        UUID cairnId,
        long checkpointSequence,
        String headHash,
        int attestationCount,
        String chainVersion,
        SignatureSuite suite,
        String canonicalStatement,
        String payloadDigest) {

    public static CheckpointDocumentResponse from(CheckpointDocument document) {
        return new CheckpointDocumentResponse(document.cairnId(), document.checkpointSequence(),
                document.headHash(), document.attestationCount(), document.chainVersion(),
                SignatureSuite.fromWire(document.suite()).orElseThrow(), document.canonicalStatement(),
                document.payloadDigest());
    }
}
