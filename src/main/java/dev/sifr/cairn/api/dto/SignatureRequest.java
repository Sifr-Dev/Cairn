package dev.sifr.cairn.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Signature envelope. {@code value} is the encoded signature (hex or base64); the
 * registry records the envelope but does not perform cryptographic verification.
 */
public record SignatureRequest(
        @NotBlank
        @Size(max = 128)
        @Pattern(regexp = "^[A-Za-z0-9._:@/-]+$", message = "keyId contains unsupported characters")
        String keyId,

        @NotBlank
        @Pattern(regexp = "^(ed25519|ecdsa-p256-sha256|rsa-pss-sha256|minisign|pgp)$",
                message = "algorithm must be one of ed25519, ecdsa-p256-sha256, rsa-pss-sha256, minisign, pgp")
        String algorithm,

        @NotBlank
        @Size(max = 1024)
        @Pattern(regexp = "^[A-Za-z0-9+/=_-]+$", message = "value must be hex or base64")
        String value) {
}
