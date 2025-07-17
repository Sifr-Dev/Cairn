package dev.sifr.cairn.service;

/** Raised when an attestation payload is not an acceptable JSON object. Mapped to 400 or 413. */
public class PayloadTooLargeException extends RuntimeException {

    public PayloadTooLargeException(int actualBytes, int limitBytes) {
        super("canonical payload is " + actualBytes + " bytes; the limit is " + limitBytes);
    }
}
