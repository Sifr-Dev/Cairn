package dev.sifr.cairn.service;

/** A key id is already registered. Key ids are global and never reused. Mapped to 409. */
public class DuplicateKeyException extends RuntimeException {

    public DuplicateKeyException(String keyId) {
        super("key id " + keyId + " is already registered");
    }
}
