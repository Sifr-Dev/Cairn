package dev.sifr.cairn.api;

import dev.sifr.cairn.api.dto.BuilderResponse;
import dev.sifr.cairn.api.dto.KeyResponse;
import dev.sifr.cairn.api.dto.KeyRotationResponse;
import dev.sifr.cairn.api.dto.RegisterBuilderRequest;
import dev.sifr.cairn.api.dto.RegisterKeyRequest;
import dev.sifr.cairn.api.dto.RevokeKeyRequest;
import dev.sifr.cairn.domain.SignatureSuite;
import dev.sifr.cairn.persistence.BuilderIdentity;
import dev.sifr.cairn.persistence.BuilderKey;
import dev.sifr.cairn.service.BuilderService;
import dev.sifr.cairn.service.CreateBuilderCommand;
import dev.sifr.cairn.service.RegisterKeyCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Trust-root administration: builder identities and their hybrid keys.
 *
 * <p>Mutations are ADMIN-only because a registered key is a statement by the
 * operator that this public key belongs to this builder. The key itself is only
 * accepted after a proof of possession over the canonical registration statement.
 */
@RestController
@RequestMapping("/api/v1/builders")
@Tag(name = "builders", description = "Builder identities and hybrid ML-DSA-65 + Ed25519 keys")
public class BuilderController {

    private final BuilderService service;

    public BuilderController(BuilderService service) {
        this.service = service;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Register a builder identity")
    @SecurityRequirement(name = "bearer-jwt")
    public ResponseEntity<BuilderResponse> create(@Valid @RequestBody RegisterBuilderRequest request,
                                                  @AuthenticationPrincipal Jwt jwt) {
        BuilderIdentity builder = service.create(new CreateBuilderCommand(request.name(),
                request.displayName(), request.description()), jwt.getSubject());
        return ResponseEntity.created(URI.create("/api/v1/builders/" + builder.getId()))
                .body(BuilderResponse.from(builder));
    }

    @GetMapping
    @PreAuthorize("hasRole('READER')")
    @Operation(summary = "List builder identities")
    @SecurityRequirement(name = "bearer-jwt")
    public List<BuilderResponse> list() {
        return service.list().stream().map(BuilderResponse::from).toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('READER')")
    @Operation(summary = "Get a builder identity")
    @SecurityRequirement(name = "bearer-jwt")
    public BuilderResponse get(@PathVariable UUID id) {
        return BuilderResponse.from(service.require(id));
    }

    @GetMapping("/{id}/keys")
    @PreAuthorize("hasRole('READER')")
    @Operation(summary = "List a builder's registered keys, including retired and revoked ones")
    @SecurityRequirement(name = "bearer-jwt")
    public List<KeyResponse> keys(@PathVariable UUID id) {
        return service.keys(id).stream().map(KeyResponse::from).toList();
    }

    @PostMapping("/{id}/keys")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Register a hybrid key after verifying its proof of possession")
    @SecurityRequirement(name = "bearer-jwt")
    public ResponseEntity<KeyResponse> register(@PathVariable UUID id,
                                                @Valid @RequestBody RegisterKeyRequest request,
                                                @AuthenticationPrincipal Jwt jwt) {
        BuilderKey key = service.registerKey(id, command(request), jwt.getSubject());
        return ResponseEntity.created(URI.create("/api/v1/builders/" + id + "/keys/" + key.getKeyId()))
                .body(KeyResponse.from(key));
    }

    @PostMapping("/{id}/keys/{keyId}/rotate")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Register a replacement key and retire the current one")
    @SecurityRequirement(name = "bearer-jwt")
    public KeyRotationResponse rotate(@PathVariable UUID id, @PathVariable String keyId,
                                      @Valid @RequestBody RegisterKeyRequest request,
                                      @AuthenticationPrincipal Jwt jwt) {
        BuilderService.Rotation rotation = service.rotate(id, keyId, command(request), jwt.getSubject());
        return new KeyRotationResponse(KeyResponse.from(rotation.replacement()),
                KeyResponse.from(rotation.retired()));
    }

    @PostMapping("/{id}/keys/{keyId}/revoke")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Revoke a key; every statement carrying it becomes untrusted")
    @SecurityRequirement(name = "bearer-jwt")
    public KeyResponse revoke(@PathVariable UUID id, @PathVariable String keyId,
                              @Valid @RequestBody RevokeKeyRequest request,
                              @AuthenticationPrincipal Jwt jwt) {
        return KeyResponse.from(service.revoke(id, keyId, request.reason(), jwt.getSubject()));
    }

    private static RegisterKeyCommand command(RegisterKeyRequest request) {
        SignatureSuite suite = SignatureSuite.fromWire(request.suite())
                .orElseThrow(() -> new IllegalArgumentException("unsupported signature suite"));
        return new RegisterKeyCommand(request.keyId(), suite, request.purpose(),
                request.ed25519PublicKey(), request.mlDsaPublicKey(), request.notBefore(),
                request.notAfter(), request.mlDsaProof(), request.ed25519Proof());
    }
}
