package dev.sifr.cairn.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Recomputes a cairn's hash chain from the stored bytes and reports every defect
 * it finds.
 *
 * <p>The verifier walks the chain in stored sequence order. Each attestation is
 * checked three times: its payload must still hash to the recorded payload digest,
 * its entry hash must recompute from its own fields plus the previous link, and the
 * previous link must equal the hash recorded by its predecessor. The final link
 * must equal the head hash recorded on the cairn, and the number of entries must
 * match the recorded count.
 *
 * <p>What this does and does not prove is discussed in {@code docs/THREAT-MODEL.md}:
 * the chain detects modification by anyone who cannot rewrite the whole chain and
 * the cairn head; it is not a substitute for an independent signature over the head.
 */
public final class ChainVerifier {

    private ChainVerifier() {
    }

    public static VerificationReport verify(ChainHeader header, List<ChainEntry> entries) {
        Objects.requireNonNull(header, "header");
        List<ChainFailure> failures = new ArrayList<>();

        String expectedGenesis = ChainHasher.genesisHash(
                header.id(), header.subject(), header.subjectDigest(), header.mediaType());
        if (!expectedGenesis.equals(header.genesisHash())) {
            failures.add(new ChainFailure(0, ChainFailure.FailureCode.GENESIS_MISMATCH,
                    "cairn header does not hash to the recorded genesis hash"));
        }

        String link = expectedGenesis;
        long expectedSequence = 1;
        int unsigned = 0;
        for (ChainEntry entry : entries) {
            if (entry.sequence() != expectedSequence) {
                failures.add(new ChainFailure(entry.sequence(), ChainFailure.FailureCode.SEQUENCE_GAP,
                        "expected sequence " + expectedSequence + " but found " + entry.sequence()));
            }
            if (!Objects.equals(entry.prevHash(), link)) {
                failures.add(new ChainFailure(entry.sequence(), ChainFailure.FailureCode.PREV_HASH_MISMATCH,
                        "previous hash does not match the preceding link"));
            }
            String recomputedPayload = ChainHasher.sha256Hex(entry.payloadJson());
            if (!recomputedPayload.equals(entry.payloadDigest())) {
                failures.add(new ChainFailure(entry.sequence(), ChainFailure.FailureCode.PAYLOAD_DIGEST_MISMATCH,
                        "stored payload no longer hashes to the recorded payload digest"));
            }
            String recomputedEntry = ChainHasher.entryHash(
                    header.id().toString(),
                    entry.sequence(),
                    entry.kind(),
                    entry.builder(),
                    entry.payloadDigest(),
                    entry.signaturesJson(),
                    entry.note(),
                    entry.prevHash());
            if (!recomputedEntry.equals(entry.entryHash())) {
                failures.add(new ChainFailure(entry.sequence(), ChainFailure.FailureCode.ENTRY_HASH_MISMATCH,
                        "entry hash does not recompute from the stored fields"));
            }
            if (entry.signaturesJson() == null || entry.signaturesJson().equals("[]")) {
                unsigned++;
            }
            // Follow the recorded hash so head tampering is reported separately from
            // an interior break rather than being masked by it.
            link = entry.entryHash();
            expectedSequence++;
        }

        if (!Objects.equals(link, header.headHash())) {
            failures.add(new ChainFailure(0, ChainFailure.FailureCode.HEAD_MISMATCH,
                    "chain head does not match the hash recorded on the cairn"));
        }
        if (entries.size() != header.attestationCount()) {
            failures.add(new ChainFailure(0, ChainFailure.FailureCode.COUNT_MISMATCH,
                    "cairn records " + header.attestationCount() + " attestations but " + entries.size() + " were stored"));
        }

        VerificationReport.Outcome outcome;
        if (entries.isEmpty()) {
            outcome = VerificationReport.Outcome.EMPTY;
        } else if (failures.isEmpty()) {
            outcome = VerificationReport.Outcome.CHAIN_INTACT;
        } else {
            outcome = VerificationReport.Outcome.CHAIN_BROKEN;
        }
        return new VerificationReport(header.id(), outcome, entries.size(), unsigned, link, header.headHash(), failures);
    }
}
