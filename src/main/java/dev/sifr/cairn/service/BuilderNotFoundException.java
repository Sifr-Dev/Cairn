package dev.sifr.cairn.service;

import java.util.UUID;

/** No builder identity with this id or name. Mapped to 404. */
public class BuilderNotFoundException extends RuntimeException {

    public BuilderNotFoundException(UUID id) {
        super("no builder with id " + id);
    }

    public BuilderNotFoundException(String name) {
        super("no builder named " + name);
    }
}
