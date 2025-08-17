package dev.sifr.cairn.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class JwtAuthoritiesConverterTest {

    private final JwtAuthoritiesConverter converter = new JwtAuthoritiesConverter();

    private static Jwt token(String claim, Object value) {
        return Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .subject("client")
                .issuedAt(Instant.now().minusSeconds(5))
                .expiresAt(Instant.now().plusSeconds(60))
                .claim(claim, value)
                .build();
    }

    private Set<String> authorities(Jwt jwt) {
        return converter.convert(jwt).stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }

    @Test
    void readerGetsOnlyReader() {
        assertThat(authorities(token("roles", List.of("reader")))).containsExactly("ROLE_READER");
    }

    @Test
    void attestorImpliesReader() {
        assertThat(authorities(token("roles", List.of("attestor"))))
                .containsExactlyInAnyOrder("ROLE_ATTESTOR", "ROLE_READER");
    }

    @Test
    void adminImpliesEveryRole() {
        assertThat(authorities(token("roles", List.of("admin"))))
                .containsExactlyInAnyOrder("ROLE_ADMIN", "ROLE_ATTESTOR", "ROLE_READER");
    }

    @Test
    void rolePrefixAndCaseAreNormalised() {
        assertThat(authorities(token("roles", List.of("ROLE_Admin")))).contains("ROLE_ADMIN");
    }

    @Test
    void unknownRolesAreIgnored() {
        assertThat(authorities(token("roles", List.of("auditor", "reader"))))
                .containsExactly("ROLE_READER");
    }

    @Test
    void scopeClaimIsAFallback() {
        assertThat(authorities(token("scope", "attestor reader")))
                .containsExactlyInAnyOrder("ROLE_ATTESTOR", "ROLE_READER");
    }

    @Test
    void tokenWithoutRoleClaimsGetsNoAuthorities() {
        assertThat(authorities(token("sub", "someone"))).isEmpty();
    }

    @Test
    void roleParsingIsStrict() {
        assertThat(Role.parse("ROLE_READER")).contains(Role.READER);
        assertThat(Role.parse(" Attestor ")).contains(Role.ATTESTOR);
        assertThat(Role.parse("root")).isEmpty();
        assertThat(Role.parse(null)).isEmpty();
        assertThatThrownBy(() -> Role.parse("x").orElseThrow()).isInstanceOf(java.util.NoSuchElementException.class);
    }
}
