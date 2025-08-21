package dev.sifr.cairn.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Register a builder identity. {@code name} is the value attestations must carry
 * in their {@code builder} field; it is write-once.
 */
public record RegisterBuilderRequest(
        @NotBlank
        @Size(max = 256)
        @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9._:@/+ -]*$",
                message = "builder name contains unsupported characters")
        String name,

        @Size(max = 512)
        String displayName,

        @Size(max = 2000)
        String description) {
}
