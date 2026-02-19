package dev.sifr.cairn.domain;

/** A located signature defect, reported alongside the chain report. */
public record SignatureFailure(long sequence, SignatureCheck.Status status, String keyId, String detail) {
}
