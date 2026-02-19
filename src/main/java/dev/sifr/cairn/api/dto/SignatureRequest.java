package dev.sifr.cairn.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * A signature envelope supplied by a client.
 *
 * <p>Version 2 is the only trusted form: {@code keyId}, {@code suite},
 * {@code payloadDigest}, {@code mlDsa} and {@code ed25519}. Version 1 fields
 * ({@code algorithm}, {@code value}) remain accepted only in the explicit
 * {@code LEGACY} migration mode and are never reported as verified.
 */
public record SignatureRequest(
        @NotBlank
        @Size(max = 128)
        @Pattern(regexp = "^[A-Za-z0-9._:@/-]+$", message = "keyId contains unsupported characters")
        String keyId,

        @Pattern(regexp = "^(ed25519|ecdsa-p256-sha256|rsa-pss-sha256|minisign|pgp)$",
                message = "algorithm must be a legacy algorithm label")
        String algorithm,

        @Size(max = 1024)
        @Pattern(regexp = "^[A-Za-z0-9+/=_-]+$", message = "value must be hex or base64")
        String value,

        Integer version,

        @Size(max = 64)
        String suite,

        @Pattern(regexp = "^sha512:[A-Za-z0-9_-]{86}$",
                message = "payloadDigest must be sha512: followed by 86 base64url characters")
        String payloadDigest,

        @Size(max = 8192)
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "mlDsa must be unpadded base64url")
        String mlDsa,

        @Size(max = 1024)
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "ed25519 must be unpadded base64url")
        String ed25519) {
}
