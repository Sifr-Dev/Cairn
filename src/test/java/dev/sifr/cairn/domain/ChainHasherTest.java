package dev.sifr.cairn.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ChainHasherTest {

    private static final UUID CAIRN_ID = UUID.fromString("6f1c2b3a-1111-4c5d-8e9f-0123456789ab");
    private static final String SUBJECT = "pkg:maven/org.example/app@1.4.2";
    private static final String DIGEST = "sha256:" + "a".repeat(64);
    private static final String MEDIA = "application/vnd.oci.image.manifest.v1+json";

    @Test
    void sha256MatchesKnownVector() {
        assertThat(ChainHasher.sha256Hex("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void genesisIsDeterministic() {
        assertThat(ChainHasher.genesisHash(CAIRN_ID, SUBJECT, DIGEST, MEDIA))
                .isEqualTo(ChainHasher.genesisHash(CAIRN_ID, SUBJECT, DIGEST, MEDIA))
                .hasSize(64)
                .matches("[0-9a-f]{64}");
    }

    @Test
    void genesisCommitsToEveryHeaderField() {
        String baseline = ChainHasher.genesisHash(CAIRN_ID, SUBJECT, DIGEST, MEDIA);
        assertThat(ChainHasher.genesisHash(UUID.randomUUID(), SUBJECT, DIGEST, MEDIA)).isNotEqualTo(baseline);
        assertThat(ChainHasher.genesisHash(CAIRN_ID, SUBJECT + "x", DIGEST, MEDIA)).isNotEqualTo(baseline);
        assertThat(ChainHasher.genesisHash(CAIRN_ID, SUBJECT, DIGEST + "0", MEDIA)).isNotEqualTo(baseline);
        assertThat(ChainHasher.genesisHash(CAIRN_ID, SUBJECT, DIGEST, "text/plain")).isNotEqualTo(baseline);
    }

    @Test
    void entryHashCommitsToEveryField() {
        String baseline = entryHash("BUILD", "builder-1", "payload", "[]", "note", "prev");
        assertThat(entryHash("SBOM", "builder-1", "payload", "[]", "note", "prev")).isNotEqualTo(baseline);
        assertThat(entryHash("BUILD", "builder-2", "payload", "[]", "note", "prev")).isNotEqualTo(baseline);
        assertThat(entryHash("BUILD", "builder-1", "payload2", "[]", "note", "prev")).isNotEqualTo(baseline);
        assertThat(entryHash("BUILD", "builder-1", "payload", "[{\"a\":1}]", "note", "prev")).isNotEqualTo(baseline);
        assertThat(entryHash("BUILD", "builder-1", "payload", "[]", "other", "prev")).isNotEqualTo(baseline);
        assertThat(entryHash("BUILD", "builder-1", "payload", "[]", "note", "prev2")).isNotEqualTo(baseline);
        assertThat(entryHash("BUILD", "builder-1", "payload", "[]", null, "prev")).isNotEqualTo(baseline);
    }

    @Test
    void sequenceIsBoundIntoTheEntryHash() {
        String first = ChainHasher.entryHash(CAIRN_ID.toString(), 1, "BUILD", "b", "p", "[]", null, "genesis");
        String second = ChainHasher.entryHash(CAIRN_ID.toString(), 2, "BUILD", "b", "p", "[]", null, "genesis");
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void framingPreventsDelimiterShifting() {
        // Concatenating these naively would produce the same string.
        String left = ChainHasher.entryHash("cairn", 1, "BUILD", "a:b", "p", "[]", null, "prev");
        String right = ChainHasher.entryHash("cairn", 1, "BUILD", "a", "b:p", "[]", null, "prev");
        assertThat(left).isNotEqualTo(right);
    }

    @Test
    void nullAndEmptyNoteAreDistinct() {
        assertThat(ChainHasher.entryHash("c", 1, "BUILD", "b", "p", "[]", null, "prev"))
                .isNotEqualTo(ChainHasher.entryHash("c", 1, "BUILD", "b", "p", "[]", "", "prev"));
    }

    @ParameterizedTest
    @CsvSource({"ed25519", "ecdsa-p256-sha256", "rsa-pss-sha256", "minisign", "pgp"})
    void signatureAlgorithmsRoundTrip(String wire) {
        assertThat(SignatureAlgorithm.fromWire(wire).wire()).isEqualTo(wire);
    }

    @Test
    void signatureOrderIsSignificant() {
        Signature a = new Signature("key-a", "ed25519", "AAAA");
        Signature b = new Signature("key-b", "ed25519", "BBBB");
        String forward = ChainHasher.entryHash("c", 1, "SIGNATURE", "b", "p",
                Signature.toCanonicalJson(List.of(a, b)), null, "prev");
        String reverse = ChainHasher.entryHash("c", 1, "SIGNATURE", "b", "p",
                Signature.toCanonicalJson(List.of(b, a)), null, "prev");
        assertThat(forward).isNotEqualTo(reverse);
    }

    private static String entryHash(String kind, String builder, String payloadDigest,
                                    String signatures, String note, String prev) {
        return ChainHasher.entryHash(CAIRN_ID.toString(), 7, kind, builder, payloadDigest, signatures, note, prev);
    }
}
