package dev.sifr.cairn.service;

/** Raised when If-Match does not name the current representation. Mapped to 412. */
public class PreconditionFailedException extends RuntimeException {

    private final String currentETag;

    public PreconditionFailedException(String currentETag) {
        super("the supplied If-Match does not match the current cairn version");
        this.currentETag = currentETag;
    }

    public String getCurrentETag() {
        return currentETag;
    }
}
