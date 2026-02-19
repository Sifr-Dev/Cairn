package dev.sifr.cairn.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChainVerifierTest {

    private static final UUID ID = UUID.fromString("0b7f7b0e-2222-4d1e-9a6c-abcdefabcdef");
    private static final String SUBJECT = "oci://registry.example/app@sha256:" + "b".repeat(64);
    private static final String DIGEST = "sha256:" + "b".repeat(64);
    private static final String MEDIA = "application/vnd.oci.image.manifest.v1+json";
    private static final String GENESIS = ChainHasher.genesisHash(ID, SUBJECT, DIGEST, MEDIA);

    @Test
    void emptyChainIsReportedAsEmpty() {
        ChainHeader header = new ChainHeader(ID, SUBJECT, DIGEST, MEDIA, GENESIS, GENESIS, 0);
        VerificationReport report = ChainVerifier.verify(header, List.of());
        assertThat(report.outcome()).isEqualTo(VerificationReport.Outcome.EMPTY);
        assertThat(report.failures()).isEmpty();
        assertThat(report.entriesChecked()).isZero();
    }

    @Test
    void intactChainIsValid() {
        Fixture fixture = chain("{\"a\":1}", "{\"b\":2}", "{\"c\":3}");
        VerificationReport report = ChainVerifier.verify(fixture.header(), fixture.entries());
        assertThat(report.outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_INTACT);
        assertThat(report.failures()).isEmpty();
        assertThat(report.entriesChecked()).isEqualTo(3);
        assertThat(report.computedHeadHash()).isEqualTo(fixture.header().headHash());
    }

    @Test
    void modifiedPayloadIsDetected() {
        Fixture fixture = chain("{\"artifact\":\"good\"}", "{\"sbom\":true}");
        List<ChainEntry> tampered = new ArrayList<>(fixture.entries());
        ChainEntry second = tampered.get(1);
        tampered.set(1, copy(second, "{\"artifact\":\"evil\"}", second.payloadDigest(), second.entryHash()));

        VerificationReport report = ChainVerifier.verify(fixture.header(), tampered);
        assertThat(report.outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_BROKEN);
        // The entry hash binds the recorded payload *digest*, so a payload edit is
        // caught by the digest check even though the entry hash still recomputes.
        assertThat(report.failures()).extracting(ChainFailure::code)
                .contains(ChainFailure.FailureCode.PAYLOAD_DIGEST_MISMATCH);
    }

    @Test
    void forgedEntryHashIsDetected() {
        Fixture fixture = chain("{\"a\":1}", "{\"b\":2}");
        List<ChainEntry> tampered = new ArrayList<>(fixture.entries());
        ChainEntry first = tampered.get(0);
        tampered.set(0, copy(first, first.payloadJson(), first.payloadDigest(), "0".repeat(64)));

        VerificationReport report = ChainVerifier.verify(fixture.header(), tampered);
        assertThat(report.outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_BROKEN);
        assertThat(report.failures()).extracting(ChainFailure::code)
                .contains(ChainFailure.FailureCode.ENTRY_HASH_MISMATCH,
                        ChainFailure.FailureCode.PREV_HASH_MISMATCH);
    }

    @Test
    void removedMiddleLinkIsDetected() {
        Fixture fixture = chain("{\"a\":1}", "{\"b\":2}", "{\"c\":3}");
        List<ChainEntry> truncated = List.of(fixture.entries().get(0), fixture.entries().get(2));

        VerificationReport report = ChainVerifier.verify(fixture.header(), truncated);
        assertThat(report.outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_BROKEN);
        assertThat(report.failures()).extracting(ChainFailure::code)
                .contains(ChainFailure.FailureCode.SEQUENCE_GAP,
                        ChainFailure.FailureCode.PREV_HASH_MISMATCH,
                        ChainFailure.FailureCode.COUNT_MISMATCH);
    }

    @Test
    void reorderedLinksAreDetected() {
        Fixture fixture = chain("{\"a\":1}", "{\"b\":2}", "{\"c\":3}");
        List<ChainEntry> reordered = List.of(
                fixture.entries().get(0), fixture.entries().get(2), fixture.entries().get(1));

        VerificationReport report = ChainVerifier.verify(fixture.header(), reordered);
        assertThat(report.outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_BROKEN);
        assertThat(report.failures()).extracting(ChainFailure::code)
                .contains(ChainFailure.FailureCode.SEQUENCE_GAP, ChainFailure.FailureCode.PREV_HASH_MISMATCH);
    }

    @Test
    void appendedLinkIsDetected() {
        Fixture fixture = chain("{\"a\":1}");
        ChainEntry extra = link(fixture.entries().get(0).entryHash(), 2, "{\"injected\":true}", "note", List.of());
        List<ChainEntry> extended = new ArrayList<>(fixture.entries());
        extended.add(extra);

        VerificationReport report = ChainVerifier.verify(fixture.header(), extended);
        assertThat(report.outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_BROKEN);
        assertThat(report.failures()).extracting(ChainFailure::code)
                .contains(ChainFailure.FailureCode.HEAD_MISMATCH, ChainFailure.FailureCode.COUNT_MISMATCH);
    }

    @Test
    void headTamperingIsDetected() {
        Fixture fixture = chain("{\"a\":1}");
        ChainHeader forged = new ChainHeader(ID, SUBJECT, DIGEST, MEDIA, GENESIS, "f".repeat(64),
                fixture.header().attestationCount());

        VerificationReport report = ChainVerifier.verify(forged, fixture.entries());
        assertThat(report.outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_BROKEN);
        assertThat(report.failures()).extracting(ChainFailure::code)
                .contains(ChainFailure.FailureCode.HEAD_MISMATCH);
    }

    @Test
    void headerTamperingIsDetected() {
        Fixture fixture = chain("{\"a\":1}");
        ChainHeader forged = new ChainHeader(ID, "pkg:maven/other/app@9.9.9", DIGEST, MEDIA, GENESIS,
                fixture.header().headHash(), fixture.header().attestationCount());

        VerificationReport report = ChainVerifier.verify(forged, fixture.entries());
        assertThat(report.outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_BROKEN);
        assertThat(report.failures()).extracting(ChainFailure::code)
                .contains(ChainFailure.FailureCode.GENESIS_MISMATCH);
    }

    @Test
    void countTamperingIsDetected() {
        Fixture fixture = chain("{\"a\":1}", "{\"b\":2}");
        ChainHeader forged = new ChainHeader(ID, SUBJECT, DIGEST, MEDIA, GENESIS, fixture.header().headHash(),
                fixture.header().attestationCount() + 1);

        VerificationReport report = ChainVerifier.verify(forged, fixture.entries());
        assertThat(report.failures()).extracting(ChainFailure::code)
                .contains(ChainFailure.FailureCode.COUNT_MISMATCH);
    }

    @Test
    void unsignedEntriesAreCounted() {
        Fixture fixture = chain("{\"a\":1}", "{\"b\":2}");
        VerificationReport report = ChainVerifier.verify(fixture.header(), fixture.entries());
        assertThat(report.unsignedEntries()).isEqualTo(2);
    }

    /**
     * Documents the boundary of hash chaining alone: an attacker who can rewrite
     * every entry, the count and the head can produce a self-consistent chain.
     * The trust layer detects this only when a signed checkpoint exists outside
     * the rewritten chain; see {@code CheckpointApiTest} and docs/TRUST.md.
     */
    @Test
    void fullyReforgedChainIsInternallyConsistent() {
        Fixture forged = chain("{\"forged\":true}", "{\"forged\":\"also\"}");
        VerificationReport report = ChainVerifier.verify(forged.header(), forged.entries());
        assertThat(report.outcome()).isEqualTo(VerificationReport.Outcome.CHAIN_INTACT);
    }

    private static Fixture chain(String... payloads) {
        List<ChainEntry> entries = new ArrayList<>();
        String prev = GENESIS;
        long sequence = 1;
        for (String payload : payloads) {
            ChainEntry entry = link(prev, sequence, payload, null, List.of());
            entries.add(entry);
            prev = entry.entryHash();
            sequence++;
        }
        ChainHeader header = new ChainHeader(ID, SUBJECT, DIGEST, MEDIA, GENESIS, prev, entries.size());
        return new Fixture(header, entries);
    }

    private static ChainEntry link(String prev, long sequence, String payloadJson, String note,
                                   List<Signature> signatures) {
        String payloadDigest = ChainHasher.sha256Hex(payloadJson);
        String signaturesJson = Signature.toCanonicalJson(signatures);
        String entryHash = ChainHasher.entryHash(ID.toString(), sequence, "BUILD", "builder-1",
                payloadDigest, signaturesJson, note, prev);
        return new ChainEntry(sequence, "BUILD", "builder-1", payloadJson, payloadDigest, signaturesJson,
                note, prev, entryHash);
    }

    private static ChainEntry copy(ChainEntry entry, String payloadJson, String payloadDigest, String entryHash) {
        return new ChainEntry(entry.sequence(), entry.kind(), entry.builder(), payloadJson, payloadDigest,
                entry.signaturesJson(), entry.note(), entry.prevHash(), entryHash);
    }

    private record Fixture(ChainHeader header, List<ChainEntry> entries) {
    }
}
