package dev.sifr.cairn.security;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Authorisation roles and their implications.
 *
 * <p>Implication is expanded explicitly when authorities are derived from a token,
 * so a single {@code "admin"} claim grants the full set without relying on
 * container-specific role hierarchy wiring.
 */
public enum Role {
    READER,
    ATTESTOR,
    ADMIN;

    public Set<Role> implied() {
        return switch (this) {
            case READER -> EnumSet.of(READER);
            case ATTESTOR -> EnumSet.of(READER, ATTESTOR);
            case ADMIN -> EnumSet.of(READER, ATTESTOR, ADMIN);
        };
    }

    public static Optional<Role> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalised = raw.trim().toUpperCase(Locale.ROOT);
        if (normalised.startsWith("ROLE_")) {
            normalised = normalised.substring("ROLE_".length());
        }
        try {
            return Optional.of(valueOf(normalised));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
