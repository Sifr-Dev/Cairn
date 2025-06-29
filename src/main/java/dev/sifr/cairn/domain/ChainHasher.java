package dev.sifr.cairn.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Hash-chain primitives for cairns.
 *
 * <p>Every attestation commits to the previous attestation's hash. The digest is
 * computed over an explicitly framed, unambiguous byte sequence rather than over
 * concatenated strings, so no field value can be shifted across a delimiter to
 * produce the same digest.
 */
public final class ChainHasher {

    /** Algorithm/format identifier written into every hash pre-image. */
    public static final String CHAIN_VERSION = "cairn-chain-v1";

    private ChainHasher() {
    }

    /**
     * Anchor of a chain: derived from the immutable cairn header. Changing the
     * subject, digest or media type of a cairn therefore invalidates every hash
     * in the chain.
     */
    public static String genesisHash(UUID cairnId, String subject, String subjectDigest, String mediaType) {
        StringBuilder sb = new StringBuilder(256);
        field(sb, "v", CHAIN_VERSION);
        field(sb, "kind", "genesis");
        field(sb, "cairn", cairnId == null ? null : cairnId.toString());
        field(sb, "subject", subject);
        field(sb, "digest", subjectDigest);
        field(sb, "media", mediaType);
        return sha256Hex(sb.toString());
    }

    /**
     * Digest of one attestation. {@code payloadDigest} is the SHA-256 of the
     * canonical payload bytes and {@code signaturesJson} is the canonical JSON
     * array of signatures exactly as stored. Signature order is significant.
     */
    public static String entryHash(
            String cairnId,
            long sequence,
            String kind,
            String builder,
            String payloadDigest,
            String signaturesJson,
            String note,
            String prevHash) {
        StringBuilder sb = new StringBuilder(512);
        field(sb, "v", CHAIN_VERSION);
        field(sb, "kind", "entry");
        field(sb, "cairn", cairnId);
        field(sb, "seq", Long.toString(sequence));
        field(sb, "type", kind);
        field(sb, "builder", builder);
        field(sb, "payload", payloadDigest);
        field(sb, "signatures", signaturesJson);
        field(sb, "note", note);
        field(sb, "prev", prevHash);
        return sha256Hex(sb.toString());
    }

    public static String sha256Hex(String value) {
        return sha256Hex(value.getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256Hex(byte[] value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", e);
        }
    }

    /**
     * Length-prefixed framing. {@code name:<utf8 length>:<value>\n} keeps the
     * encoding unambiguous; {@code name:~} marks a null value, distinct from an
     * empty string.
     */
    private static void field(StringBuilder sb, String name, String value) {
        if (value == null) {
            sb.append(name).append(':').append('~').append('\n');
            return;
        }
        sb.append(name).append(':').append(value.getBytes(StandardCharsets.UTF_8).length)
                .append(':').append(value).append('\n');
    }
}
