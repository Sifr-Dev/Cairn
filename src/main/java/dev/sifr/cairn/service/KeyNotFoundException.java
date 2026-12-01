package dev.sifr.cairn.service;

/** A key id is unknown or belongs to another builder. Mapped to 404. */
public class KeyNotFoundException extends RuntimeException {

    public KeyNotFoundException(String keyId) {
        super("no registered key " + keyId);
    }
}
