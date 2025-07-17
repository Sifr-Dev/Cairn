package dev.sifr.cairn.service;

/** Raised when a (subject, digest) pair already has a cairn. Mapped to 409. */
public class DuplicateCairnException extends RuntimeException {

    public DuplicateCairnException(String subject, String digest) {
        super("a cairn already exists for subject " + subject + " and digest " + digest);
    }
}
