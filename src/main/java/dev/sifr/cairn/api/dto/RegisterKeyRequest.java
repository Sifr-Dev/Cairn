package dev.sifr.cairn.api.dto;

import dev.sifr.cairn.domain.KeyPurpose;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/**
 * Register or rotate a hybrid public key. The two proofs are signatures over the
 * canonical key-registration statement; they prove possession of both private keys.
 */
public record RegisterKeyRequest(
        @NotBlank
        @Size(max = 128)
        @Pattern(regexp = "^[A-Za-z0-9._:@/-]+$", message = "keyId contains unsupported characters")
        String keyId,

        @NotBlank
        @Pattern(regexp = "^hybrid-ml-dsa-65\\+ed25519$",
                message = "suite must be hybrid-ml-dsa-65+ed25519")
        String suite,

        @NotNull KeyPurpose purpose,

        @NotBlank
        @Size(max = 128)
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "ed25519PublicKey must be unpadded base64url")
        String ed25519PublicKey,

        @NotBlank
        @Size(max = 4096)
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "mlDsaPublicKey must be unpadded base64url")
        String mlDsaPublicKey,

        @NotNull Instant notBefore,

        Instant notAfter,

        @NotBlank
        @Size(max = 8192)
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "mlDsaProof must be unpadded base64url")
        String mlDsaProof,

        @NotBlank
        @Size(max = 1024)
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "ed25519Proof must be unpadded base64url")
        String ed25519Proof) {
}
