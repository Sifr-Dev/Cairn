package dev.sifr.cairn.security;

import dev.sifr.cairn.api.ProblemWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/** 403 responses as problem+json; the body never discloses which role was required. */
@Component
public class ProblemAccessDeniedHandler implements AccessDeniedHandler {

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        ProblemWriter.write(request, response, HttpServletResponse.SC_FORBIDDEN,
                "Forbidden", "the authenticated principal lacks the required role");
    }
}
