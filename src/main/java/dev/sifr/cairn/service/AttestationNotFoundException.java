package dev.sifr.cairn.service;

import java.util.UUID;

/** Mapped to 404 when a chain position does not exist. */
public class AttestationNotFoundException extends RuntimeException {

    public AttestationNotFoundException(UUID cairnId, long sequence) {
        super("cairn " + cairnId + " has no attestation at sequence " + sequence);
    }
}
