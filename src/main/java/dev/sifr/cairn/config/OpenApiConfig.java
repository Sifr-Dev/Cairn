package dev.sifr.cairn.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    @Bean
    OpenAPI cairnOpenApi(ObjectProvider<BuildProperties> buildProperties) {
        String version = buildProperties.getIfAvailable(() -> null) == null
                ? "0.1.0"
                : buildProperties.getObject().getVersion();
        return new OpenAPI()
                .info(new Info()
                        .title("Cairn")
                        .version(version)
                        .summary("Tamper-evident artifact provenance registry")
                        .description("""
                                Immutable cairns record a build artifact, the inputs that produced it and the
                                attestations that vouch for it. Every attestation commits to its predecessor's
                                SHA-256 digest, so a modified, reordered or removed link is detectable by
                                recomputing the chain.

                                Append requires If-Match with the cairn's current ETag. Reads support
                                If-None-Match and return 304 when unchanged. Errors are RFC 7807 problem+json.
                                """)
                        .license(new License().name("MIT").url("https://opensource.org/licenses/MIT")))
                .components(new Components().addSecuritySchemes("bearer-jwt",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("HS256 JWT with a roles claim: reader, attestor or admin.")));
    }
}
