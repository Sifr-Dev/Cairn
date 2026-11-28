package dev.sifr.cairn.service;

/** Raised for a syntactically invalid If-Match header. Mapped to 400. */
public class InvalidPreconditionException extends RuntimeException {

    public InvalidPreconditionException(String header) {
        super("If-Match must be a cairn ETag such as \"v3\", a list of ETags, or *, but was: " + header);
    }
}
