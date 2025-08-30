package dev.sifr.cairn.service;

/** A checkpoint submission does not match the current head/sequence. Mapped to 409. */
public class CheckpointConflictException extends RuntimeException {

    public CheckpointConflictException(String message) {
        super(message);
    }
}
