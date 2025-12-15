package dev.sifr.cairn.service;

/** A checkpoint submission. The head and count are taken from the current cairn, never from the client. */
public record SubmitCheckpointCommand(
        long checkpointSequence,
        String keyId,
        String mlDsaSignature,
        String ed25519Signature) {
}
