package dev.sifr.cairn.config;

import jakarta.annotation.PostConstruct;
import java.util.Set;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Refuses to start a production instance with development credentials. The dev
 * values are published in this repository, so accepting them in production would
 * be equivalent to having no authentication at all.
 */
@Component
@Profile("prod")
public class ProductionSafetyCheck {

    static final String DEV_JWT_SECRET = "cairn-development-secret-change-me-0123456789";
    static final Set<String> DEV_CLIENT_SECRETS = Set.of(
            "reader-dev-secret", "attestor-dev-secret", "admin-dev-secret");

    private final JwtProperties jwt;
    private final SecurityProperties security;

    public ProductionSafetyCheck(JwtProperties jwt, SecurityProperties security) {
        this.jwt = jwt;
        this.security = security;
    }

    @PostConstruct
    void validateAtStartup() {
        validate(jwt, security);
    }

    static void validate(JwtProperties jwt, SecurityProperties security) {
        if (DEV_JWT_SECRET.equals(jwt.secret())) {
            throw new IllegalStateException(
                    "cairn.security.jwt.secret still has the development value; set CAIRN_JWT_SECRET");
        }
        if (jwt.secret().length() < 32) {
            throw new IllegalStateException("cairn.security.jwt.secret must be at least 32 bytes");
        }
        for (SecurityProperties.Client client : security.clients()) {
            if (DEV_CLIENT_SECRETS.contains(client.secret())) {
                String variable = "CAIRN_" + client.id().toUpperCase(java.util.Locale.ROOT) + "_SECRET";
                throw new IllegalStateException("client " + client.id()
                        + " still uses a development secret; set " + variable);
            }
        }
    }
}
