package dev.sifr.cairn.service;

import dev.sifr.cairn.domain.SignatureCheck;

/** A hybrid signature, registration proof or checkpoint proof did not verify. Mapped to 422. */
public class InvalidSignatureException extends RuntimeException {

    private final SignatureCheck.Status status;
    private final String keyId;

    public InvalidSignatureException(SignatureCheck.Status status, String keyId, String detail) {
        super(detail == null ? status.name() : status.name() + ": " + detail);
        this.status = status;
        this.keyId = keyId;
    }

    public SignatureCheck.Status getStatus() {
        return status;
    }

    public String getKeyId() {
        return keyId;
    }
}
