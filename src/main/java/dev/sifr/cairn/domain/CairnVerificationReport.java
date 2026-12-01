package dev.sifr.cairn.domain;

/**
 * The full verification result. {@code chain} answers "were these bytes modified
 * in storage?"; {@code trust} answers "who signed them, and does the head match an
 * externally signed checkpoint?". They are never collapsed into one ambiguous
 * boolean.
 */
public record CairnVerificationReport(VerificationReport chain, TrustReport trust) {
}
