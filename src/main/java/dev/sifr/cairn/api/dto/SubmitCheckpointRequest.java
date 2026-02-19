package dev.sifr.cairn.api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Submit an externally produced hybrid signature over the checkpoint document
 * returned by {@code GET /cairns/{id}/checkpoint}. The client does not send the
 * head or count; the registry always uses its current values.
 */
public record SubmitCheckpointRequest(
        @Min(1) long checkpointSequence,

        @NotBlank
        @Size(max = 128)
        @Pattern(regexp = "^[A-Za-z0-9._:@/-]+$", message = "keyId contains unsupported characters")
        String keyId,

        @NotBlank
        @Size(max = 8192)
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "mlDsaSignature must be unpadded base64url")
        String mlDsaSignature,

        @NotBlank
        @Size(max = 1024)
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "ed25519Signature must be unpadded base64url")
        String ed25519Signature) {
}
