package dev.sifr.cairn.domain;

import java.util.UUID;

/**
 * The exact document an external signer should sign for the next checkpoint.
 * The client signs {@code canonicalStatement} with the hybrid suite and submits
 * the two signatures; the registry reconstructs and verifies the same bytes.
 */
public record CheckpointDocument(
        UUID cairnId,
        long checkpointSequence,
        String headHash,
        int attestationCount,
        String chainVersion,
        String suite,
        String canonicalStatement,
        String payloadDigest) {
}
