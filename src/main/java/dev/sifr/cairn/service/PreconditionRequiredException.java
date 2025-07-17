package dev.sifr.cairn.service;

/** Raised when a state-changing request omits If-Match. Mapped to 428. */
public class PreconditionRequiredException extends RuntimeException {

    public PreconditionRequiredException(String message) {
        super(message);
    }
}
