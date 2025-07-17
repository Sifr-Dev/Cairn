package dev.sifr.cairn.security;

import java.util.Collection;
import java.util.List;
import java.util.TreeSet;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Maps the {@code roles} claim (and, as a fallback, space-separated {@code scope})
 * to Spring Security authorities, adding implied roles.
 */
@Component
public class JwtAuthoritiesConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        TreeSet<String> authorities = new TreeSet<>();
        for (String claimed : roles(jwt)) {
            Role.parse(claimed).ifPresent(role -> role.implied()
                    .forEach(implied -> authorities.add("ROLE_" + implied.name())));
        }
        return authorities.stream().map(SimpleGrantedAuthority::new).map(GrantedAuthority.class::cast).toList();
    }

    private static List<String> roles(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList("roles");
        if (roles != null && !roles.isEmpty()) {
            return roles;
        }
        String scope = jwt.getClaimAsString("scope");
        if (scope == null || scope.isBlank()) {
            return List.of();
        }
        return List.of(scope.trim().split("\\s+"));
    }
}
