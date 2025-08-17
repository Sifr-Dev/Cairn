package dev.sifr.cairn.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class ProductionSafetyCheckTest {

    private static JwtProperties jwt(String secret) {
        return new JwtProperties(secret, "cairn", java.time.Duration.ofMinutes(15));
    }

    private static SecurityProperties clients(String secret) {
        return new SecurityProperties(List.of(
                new SecurityProperties.Client("reader", secret, List.of("reader"))));
    }

    @Test
    void rejectsThePublishedDevelopmentJwtSecret() {
        assertThatThrownBy(() -> ProductionSafetyCheck.validate(jwt(ProductionSafetyCheck.DEV_JWT_SECRET),
                clients("production-reader-secret-value")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CAIRN_JWT_SECRET");
    }

    @Test
    void rejectsShortSecrets() {
        assertThatThrownBy(() -> ProductionSafetyCheck.validate(jwt("too-short"),
                clients("production-reader-secret-value")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
    }

    @Test
    void rejectsDevelopmentClientSecrets() {
        assertThatThrownBy(() -> ProductionSafetyCheck.validate(jwt("a".repeat(40)), clients("reader-dev-secret")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CAIRN_READER_SECRET");
    }

    @Test
    void acceptsProductionGradeConfiguration() {
        assertThatCode(() -> ProductionSafetyCheck.validate(jwt("b".repeat(48)), clients("a-real-client-secret")))
                .doesNotThrowAnyException();
    }
}
