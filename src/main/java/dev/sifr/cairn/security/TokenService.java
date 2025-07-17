package dev.sifr.cairn.security;

import dev.sifr.cairn.config.SecurityProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/**
 * Minimal client-credentials issuer.
 *
 * <p>Tokens are short-lived HS256 JWTs carrying a {@code roles} claim. Secrets are
 * compared in constant time. This is deliberately small: it makes the service
 * self-contained, but an external IdP with asymmetric keys is the correct
 * production arrangement.
 */
@Service
public class TokenService {

    private final JwtEncoder encoder;
    private final SecurityProperties security;
    private final dev.sifr.cairn.config.JwtProperties jwt;

    public TokenService(JwtEncoder encoder, SecurityProperties security, dev.sifr.cairn.config.JwtProperties jwt) {
        this.encoder = encoder;
        this.security = security;
        this.jwt = jwt;
    }

    public IssuedToken issue(String clientId, String clientSecret) {
        SecurityProperties.Client client = security.find(clientId);
        if (client == null || !constantTimeEquals(client.secret(), clientSecret)) {
            // Same message and comparable work for unknown client and wrong secret.
            throw new BadCredentialsException("invalid client credentials");
        }
        Instant now = Instant.now();
        Instant expiresAt = now.plus(jwt.ttl());
        List<String> roles = client.roles().stream()
                .map(role -> role.trim().toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwt.issuer())
                .subject(client.id())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .id(UUID.randomUUID().toString())
                .claim("roles", roles)
                .claim("scope", String.join(" ", roles))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, expiresAt, roles);
    }

    private static boolean constantTimeEquals(String expected, String supplied) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8));
    }

    public record IssuedToken(String value, Instant expiresAt, List<String> roles) {
    }
}
