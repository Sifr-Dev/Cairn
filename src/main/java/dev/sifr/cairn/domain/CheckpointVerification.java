package dev.sifr.cairn.domain;

/** The latest checkpoint and what verification concluded about it. */
public record CheckpointVerification(
        long sequence,
        String keyId,
        String headHash,
        int attestationCount,
        CheckpointState state,
        SignatureCheck signatureCheck,
        String detail) {

    public static CheckpointVerification none() {
        return new CheckpointVerification(0, null, null, 0, CheckpointState.CHECKPOINT_MISSING, null,
                "no external checkpoint has been recorded");
    }
}
