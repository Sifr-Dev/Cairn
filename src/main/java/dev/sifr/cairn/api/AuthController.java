package dev.sifr.cairn.api;

import dev.sifr.cairn.api.dto.TokenRequest;
import dev.sifr.cairn.api.dto.TokenResponse;
import dev.sifr.cairn.security.TokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Client-credentials endpoint for the embedded issuer. Enabled so the service can
 * be run and tested without an external identity provider; see README before
 * deploying it.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "auth", description = "Token issuance")
public class AuthController {

    private final TokenService tokenService;

    public AuthController(TokenService tokenService) {
        this.tokenService = tokenService;
    }

    @PostMapping("/token")
    @Operation(summary = "Exchange client credentials for a bearer token")
    public ResponseEntity<TokenResponse> token(@Valid @RequestBody TokenRequest request) {
        TokenService.IssuedToken issued = tokenService.issue(request.clientId(), request.clientSecret());
        TokenResponse body = new TokenResponse(
                issued.value(),
                "Bearer",
                Math.max(0, issued.expiresAt().getEpochSecond() - java.time.Instant.now().getEpochSecond()),
                issued.expiresAt(),
                issued.roles());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
