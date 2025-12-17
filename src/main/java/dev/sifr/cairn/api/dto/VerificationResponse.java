package dev.sifr.cairn.api.dto;

import dev.sifr.cairn.domain.CairnStatus;
import dev.sifr.cairn.domain.CairnVerificationReport;
import dev.sifr.cairn.domain.ChainFailure;
import dev.sifr.cairn.domain.CheckpointVerification;
import dev.sifr.cairn.domain.SignatureFailure;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Verification result with separate chain, signature, checkpoint and trust states.
 *
 * <p>{@code outcome} is retained as a compatibility alias for the chain result,
 * but its values are explicit: {@code CHAIN_INTACT}, {@code CHAIN_BROKEN} or
 * {@code EMPTY}. It never claims that a builder signed anything.
 */
public record VerificationResponse(
        UUID cairnId,
        String outcome,
        String chainState,
        int entriesChecked,
        int unsignedEntries,
        int signatureVerifiedEntries,
        int legacyEntries,
        String computedHeadHash,
        String recordedHeadHash,
        List<ChainFailure> failures,
        String signatureState,
        String trustState,
        String checkpointState,
        List<SignatureFailure> signatureFailures,
        CheckpointVerification checkpoint,
        CairnStatus status,
        Instant verifiedAt,
        long durationMicros) {

    public static VerificationResponse from(CairnVerificationReport report, CairnStatus status,
                                            Instant verifiedAt, long durationMicros) {
        String chainState = report.chain().outcome().name();
        return new VerificationResponse(
                report.chain().cairnId(),
                chainState,
                chainState,
                report.chain().entriesChecked(),
                report.trust().unsignedEntries(),
                report.trust().signedEntries(),
                report.trust().legacyEntries(),
                report.chain().computedHeadHash(),
                report.chain().recordedHeadHash(),
                report.chain().failures(),
                report.trust().signatureState().name(),
                report.trust().trustState().name(),
                report.trust().checkpointState().name(),
                report.trust().failures(),
                report.trust().checkpoint(),
                status,
                verifiedAt,
                durationMicros);
    }
}
