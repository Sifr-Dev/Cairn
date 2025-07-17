package dev.sifr.cairn.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TokenRequest(
        @NotBlank @Size(max = 128) String clientId,
        @NotBlank @Size(max = 256) String clientSecret) {
}
