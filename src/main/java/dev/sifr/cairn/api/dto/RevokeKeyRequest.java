package dev.sifr.cairn.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RevokeKeyRequest(
        @NotBlank
        @Size(max = 500)
        String reason) {
}
