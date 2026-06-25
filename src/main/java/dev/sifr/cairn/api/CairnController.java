package dev.sifr.cairn.api;

import dev.sifr.cairn.api.dto.AppendAttestationRequest;
import dev.sifr.cairn.api.dto.AttestationResponse;
import dev.sifr.cairn.api.dto.CairnDetailResponse;
import dev.sifr.cairn.api.dto.CairnResponse;
import dev.sifr.cairn.api.dto.CheckpointDocumentResponse;
import dev.sifr.cairn.api.dto.CheckpointResponse;
import dev.sifr.cairn.api.dto.CreateCairnRequest;
import dev.sifr.cairn.api.dto.PageResponse;
import dev.sifr.cairn.api.dto.RevokeRequest;
import dev.sifr.cairn.api.dto.SubmitCheckpointRequest;
import dev.sifr.cairn.api.dto.VerificationResponse;
import dev.sifr.cairn.domain.AttestationKind;
import dev.sifr.cairn.domain.CairnStatus;
import dev.sifr.cairn.domain.CairnVerificationReport;
import dev.sifr.cairn.domain.ETags;
import dev.sifr.cairn.persistence.Attestation;
import dev.sifr.cairn.persistence.Cairn;
import dev.sifr.cairn.persistence.CairnCheckpoint;
import dev.sifr.cairn.service.AppendAttestationCommand;
import dev.sifr.cairn.service.AttestationNotFoundException;
import dev.sifr.cairn.service.CairnService;
import dev.sifr.cairn.service.CreateCairnCommand;
import dev.sifr.cairn.service.InvalidPreconditionException;
import dev.sifr.cairn.service.PreconditionFailedException;
import dev.sifr.cairn.service.PreconditionRequiredException;
import dev.sifr.cairn.service.SubmitCheckpointCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Registry API.
 *
 * <p>Reads are unconditional or conditional via {@code If-None-Match}; the only
 * state-changing operations are append, verify and revoke. Append requires
 * {@code If-Match} so two producers cannot silently fork a chain.
 */
@RestController
@RequestMapping("/api/v1/cairns")
@Tag(name = "cairns", description = "Artifact provenance records and their hash chains")
public class CairnController {

    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final CairnService service;
    private final ApiMapper mapper;

    public CairnController(CairnService service, ApiMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @PostMapping
    @PreAuthorize("hasRole('ATTESTOR')")
    @Operation(summary = "Create a cairn",
            description = "Registers an immutable provenance header for one artifact digest. The genesis hash commits to the subject, digest and media type.")
    @SecurityRequirement(name = "bearer-jwt")
    public ResponseEntity<CairnResponse> create(@Valid @RequestBody CreateCairnRequest request,
                                                @AuthenticationPrincipal Jwt jwt) {
        Cairn cairn = service.create(new CreateCairnCommand(request.subject(), request.subjectDigest(),
                request.mediaType(), request.description()), jwt.getSubject());
        return ResponseEntity.created(URI.create("/api/v1/cairns/" + cairn.getId()))
                .eTag(ETags.of(cairn.getVersion()))
                .body(CairnResponse.from(cairn));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('READER')")
    @Operation(summary = "Get a cairn with its full chain")
    @SecurityRequirement(name = "bearer-jwt")
    public ResponseEntity<CairnDetailResponse> get(@PathVariable UUID id,
                                                   @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
                                                   String ifNoneMatch) {
        Cairn cairn = service.require(id);
        long version = cairn.getVersion();
        if (ETags.matches(ifNoneMatch, version)) {
            return ResponseEntity.status(304).eTag(ETags.of(version)).build();
        }
        CairnDetailResponse body = detail(cairn, service.chain(id));
        return ResponseEntity.ok()
                .eTag(ETags.of(version))
                .cacheControl(CacheControl.noCache())
                .body(body);
    }

    @GetMapping
    @PreAuthorize("hasRole('READER')")
    @Operation(summary = "List cairns",
            description = "Filters are conjunctive. Ordering is stable: created_at descending, then id descending.")
    @SecurityRequirement(name = "bearer-jwt")
    public ResponseEntity<PageResponse<CairnResponse>> list(
            @RequestParam(required = false) @Size(max = 512) String subject,
            @RequestParam(required = false)
            @Pattern(regexp = "^sha256:[a-f0-9]{64}$", message = "digest must be sha256:<64 lowercase hex>")
            String digest,
            @RequestParam(required = false) CairnStatus status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        Page<Cairn> result = service.search(subject, digest, status, PageRequest.of(page, size, DEFAULT_SORT));
        PageResponse<CairnResponse> body = PageResponse.of(result.map(CairnResponse::from));
        return ResponseEntity.ok()
                .header("X-Total-Count", Long.toString(result.getTotalElements()))
                .body(body);
    }

    @GetMapping("/{id}/attestations")
    @PreAuthorize("hasRole('READER')")
    @Operation(summary = "List a cairn's attestations in chain order")
    @SecurityRequirement(name = "bearer-jwt")
    public ResponseEntity<PageResponse<AttestationResponse>> attestations(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        Page<Attestation> result = service.attestations(id,
                PageRequest.of(page, size, Sort.by(Sort.Order.asc("sequence"), Sort.Order.asc("id"))));
        return ResponseEntity.ok(PageResponse.of(result.map(mapper::attestation)));
    }

    @GetMapping("/{id}/attestations/{sequence}")
    @PreAuthorize("hasRole('READER')")
    @Operation(summary = "Get one attestation by chain position")
    @SecurityRequirement(name = "bearer-jwt")
    public ResponseEntity<AttestationResponse> attestation(@PathVariable UUID id,
                                                           @PathVariable @Min(1) long sequence) {
        return service.chain(id).stream()
                .filter(attestation -> attestation.getSequence() == sequence)
                .findFirst()
                .map(mapper::attestation)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new AttestationNotFoundException(id, sequence));
    }

    @PostMapping("/{id}/attestations")
    @PreAuthorize("hasRole('ATTESTOR')")
    @Operation(summary = "Append an attestation",
            description = "Requires If-Match with the current cairn ETag. The new entry commits to its predecessor's hash.")
    @SecurityRequirement(name = "bearer-jwt")
    public ResponseEntity<AttestationResponse> append(
            @PathVariable UUID id,
            @Valid @RequestBody AppendAttestationRequest request,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @AuthenticationPrincipal Jwt jwt) {
        Cairn current = service.require(id);
        long expectedVersion = requireVersionMatch(ifMatch, current.getVersion());
        AttestationKind kind = request.kind();
        Attestation attestation = service.append(id,
                new AppendAttestationCommand(kind, request.builder(), request.predicate(),
                        mapper.toEnvelopes(request.signatures()), request.note()),
                expectedVersion, jwt.getSubject());
        long newVersion = attestation.getCairn().getVersion();
        return ResponseEntity.created(URI.create("/api/v1/cairns/" + id + "/attestations/" + attestation.getSequence()))
                .eTag(ETags.of(newVersion))
                .body(mapper.attestation(attestation));
    }

    @PostMapping("/{id}/verify")
    @PreAuthorize("hasRole('ATTESTOR')")
    @Operation(summary = "Verify chain integrity, signatures and the latest checkpoint",
            description = "Recomputes every link from stored bytes, verifies registered hybrid signatures "
                    + "and compares the head with the latest externally signed checkpoint. Chain linkage, "
                    + "signature state and trust state are reported separately.")
    @SecurityRequirement(name = "bearer-jwt")
    public ResponseEntity<VerificationResponse> verify(@PathVariable UUID id,
                                                       @AuthenticationPrincipal Jwt jwt) {
        long started = System.nanoTime();
        CairnVerificationReport report = service.verify(id, jwt.getSubject());
        long micros = (System.nanoTime() - started) / 1_000;
        Cairn cairn = service.require(id);
        VerificationResponse body = VerificationResponse.from(report, cairn.getStatus(),
                cairn.getLastVerifiedAt() == null ? Instant.now() : cairn.getLastVerifiedAt(), micros);
        return ResponseEntity.ok().eTag(ETags.of(cairn.getVersion())).body(body);
    }

    @GetMapping("/{id}/checkpoint")
    @PreAuthorize("hasRole('READER')")
    @Operation(summary = "Get the canonical next checkpoint document",
            description = "Sign this document offline with a registered checkpoint key and submit it to "
                    + "the checkpoints endpoint. The registry never holds private keys.")
    @SecurityRequirement(name = "bearer-jwt")
    public CheckpointDocumentResponse checkpointDocument(@PathVariable UUID id) {
        return CheckpointDocumentResponse.from(service.checkpointDocument(id));
    }

    @GetMapping("/{id}/checkpoints")
    @PreAuthorize("hasRole('READER')")
    @Operation(summary = "List stored external checkpoints")
    @SecurityRequirement(name = "bearer-jwt")
    public List<CheckpointResponse> checkpoints(@PathVariable UUID id) {
        return service.checkpoints(id).stream().map(CheckpointResponse::from).toList();
    }

    @PostMapping("/{id}/checkpoints")
    @PreAuthorize("hasRole('ATTESTOR')")
    @Operation(summary = "Submit an externally signed checkpoint",
            description = "Requires a hybrid ML-DSA-65 + Ed25519 signature over the current checkpoint "
                    + "document. The head and attestation count are taken from the stored cairn.")
    @SecurityRequirement(name = "bearer-jwt")
    public ResponseEntity<CheckpointResponse> submitCheckpoint(
            @PathVariable UUID id,
            @Valid @RequestBody SubmitCheckpointRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        CairnCheckpoint checkpoint = service.submitCheckpoint(id,
                new SubmitCheckpointCommand(request.checkpointSequence(), request.keyId(),
                        request.mlDsaSignature(), request.ed25519Signature()), jwt.getSubject());
        Cairn cairn = service.require(id);
        return ResponseEntity.created(URI.create("/api/v1/cairns/" + id + "/checkpoints/"
                        + checkpoint.getCheckpointSequence()))
                .eTag(ETags.of(cairn.getVersion()))
                .body(CheckpointResponse.from(checkpoint));
    }

    @PostMapping("/{id}/revoke")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Revoke a cairn",
            description = "Marks a cairn as withdrawn. The chain is preserved; further attestations are rejected.")
    @SecurityRequirement(name = "bearer-jwt")
    public ResponseEntity<CairnResponse> revoke(@PathVariable UUID id,
                                                @Valid @RequestBody RevokeRequest request,
                                                @AuthenticationPrincipal Jwt jwt) {
        Cairn cairn = service.revoke(id, request.reason(), jwt.getSubject());
        return ResponseEntity.ok().eTag(ETags.of(cairn.getVersion())).body(CairnResponse.from(cairn));
    }

    private CairnDetailResponse detail(Cairn cairn, List<Attestation> chain) {
        return new CairnDetailResponse(CairnResponse.from(cairn), chain.stream().map(mapper::attestation).toList());
    }

    /**
     * Requires If-Match and returns the version the caller believes is current.
     * {@code *} means "any current version" and resolves to that version.
     */
    private static long requireVersionMatch(String ifMatch, long currentVersion) {
        if (ifMatch == null || ifMatch.isBlank()) {
            throw new PreconditionRequiredException(
                    "append requires an If-Match header carrying the cairn's current ETag");
        }
        Long requested;
        try {
            requested = ETags.parseVersion(ifMatch);
        } catch (IllegalArgumentException e) {
            throw new InvalidPreconditionException(ifMatch);
        }
        if (requested == null) {
            return currentVersion;
        }
        if (requested != currentVersion) {
            throw new PreconditionFailedException(ETags.of(currentVersion));
        }
        return requested;
    }
}
