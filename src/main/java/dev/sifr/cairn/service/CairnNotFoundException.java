package dev.sifr.cairn.service;

import java.util.UUID;

/** Raised when a cairn or attestation does not exist. Mapped to 404. */
public class CairnNotFoundException extends RuntimeException {

    public CairnNotFoundException(UUID id) {
        super("no cairn with id " + id);
    }
}
