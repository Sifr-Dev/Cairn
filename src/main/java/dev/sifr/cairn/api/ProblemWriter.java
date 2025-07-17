package dev.sifr.cairn.api;

import dev.sifr.cairn.domain.CanonicalJson;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Writes RFC 7807 {@code application/problem+json} bodies from places that run
 * before or outside Spring MVC's exception handling (the security filter chain and
 * the rate limiter).
 */
public final class ProblemWriter {

    public static final String CORRELATION_ID_ATTRIBUTE = "cairn.correlationId";

    private ProblemWriter() {
    }

    public static void write(HttpServletRequest request, HttpServletResponse response, int status,
                             String title, String detail) throws IOException {
        response.resetBuffer();
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String correlationId = correlationId(request);
        StringBuilder body = new StringBuilder(192);
        body.append('{')
                .append("\"type\":").append(CanonicalJson.quote(typeFor(status)))
                .append(",\"title\":").append(CanonicalJson.quote(title))
                .append(",\"status\":").append(status)
                .append(",\"detail\":").append(CanonicalJson.quote(detail))
                .append(",\"instance\":").append(CanonicalJson.quote(request.getRequestURI()));
        if (correlationId != null) {
            body.append(",\"correlationId\":").append(CanonicalJson.quote(correlationId));
        }
        body.append('}');
        response.getWriter().write(body.toString());
        response.flushBuffer();
    }

    public static String correlationId(HttpServletRequest request) {
        Object value = request.getAttribute(CORRELATION_ID_ATTRIBUTE);
        return value == null ? null : value.toString();
    }

    private static String typeFor(int status) {
        return switch (status) {
            case 401 -> "https://cairn.dev/problems/unauthenticated";
            case 403 -> "https://cairn.dev/problems/forbidden";
            case 429 -> "https://cairn.dev/problems/rate-limited";
            default -> "about:blank";
        };
    }
}
