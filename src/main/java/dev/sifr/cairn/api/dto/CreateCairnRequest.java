package dev.sifr.cairn.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * A subject is any URI-shaped artifact identity ({@code pkg:maven/...},
 * {@code oci://...}, {@code git+https://...}). The digest is the immutable
 * content address the cairn is about.
 */
public record CreateCairnRequest(
        @NotBlank
        @Size(max = 512)
        @Pattern(regexp = "^[A-Za-z][A-Za-z0-9+.-]*:\\S+$",
                message = "must be a URI such as pkg:maven/org.example/app@1.4.2 or oci://registry/app@sha256:...")
        String subject,

        @NotBlank
        @Pattern(regexp = "^sha256:[a-f0-9]{64}$", message = "must be sha256: followed by 64 lowercase hex characters")
        String subjectDigest,

        @NotBlank
        @Size(max = 128)
        @Pattern(regexp = "^[a-z0-9][a-z0-9.+-]*/[A-Za-z0-9][A-Za-z0-9.+-]*$",
                message = "must be a media type such as application/vnd.oci.image.manifest.v1+json")
        String mediaType,

        @Size(max = 2000)
        String description) {
}
