package dev.sifr.cairn.service;

/** Raised when an operation is not legal for the cairn's current state. Mapped to 409. */
public class InvalidStateException extends RuntimeException {

    public InvalidStateException(String message) {
        super(message);
    }
}
