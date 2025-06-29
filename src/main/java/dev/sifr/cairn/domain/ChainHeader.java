package dev.sifr.cairn.domain;

import java.util.UUID;

/** Immutable header fields of a cairn that the chain commits to. */
public record ChainHeader(
        UUID id,
        String subject,
        String subjectDigest,
        String mediaType,
        String genesisHash,
        String headHash,
        int attestationCount) {
}
