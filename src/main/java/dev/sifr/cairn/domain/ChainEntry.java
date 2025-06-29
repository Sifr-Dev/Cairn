package dev.sifr.cairn.domain;

/**
 * The fields of one attestation that participate in the hash chain.
 *
 * <p>Deliberately a plain record: {@link ChainVerifier} has no dependency on JPA,
 * so tamper detection can be tested without a database.
 */
public record ChainEntry(
        long sequence,
        String kind,
        String builder,
        String payloadJson,
        String payloadDigest,
        String signaturesJson,
        String note,
        String prevHash,
        String entryHash) {
}
