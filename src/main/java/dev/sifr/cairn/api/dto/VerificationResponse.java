package dev.sifr.cairn.api.dto;

import dev.sifr.cairn.domain.ChainFailure;
import dev.sifr.cairn.domain.CairnStatus;
import dev.sifr.cairn.domain.VerificationReport;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record VerificationResponse(
        UUID cairnId,
        String outcome,
        int entriesChecked,
        int unsignedEntries,
        String computedHeadHash,
        String recordedHeadHash,
        List<ChainFailure> failures,
        CairnStatus status,
        Instant verifiedAt,
        long durationMicros) {

    public static VerificationResponse from(VerificationReport report, CairnStatus status,
                                            Instant verifiedAt, long durationMicros) {
        return new VerificationResponse(report.cairnId(), report.outcome().name(), report.entriesChecked(),
                report.unsignedEntries(), report.computedHeadHash(), report.recordedHeadHash(),
                report.failures(), status, verifiedAt, durationMicros);
    }
}
