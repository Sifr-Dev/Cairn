package dev.sifr.cairn.service;

/** A builder name is already registered. Mapped to 409. */
public class DuplicateBuilderException extends RuntimeException {

    public DuplicateBuilderException(String name) {
        super("a builder named " + name + " already exists");
    }
}
