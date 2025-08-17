package dev.sifr.cairn.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void generatesIdAndPutsItInMdcForTheRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/cairns");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seen = new AtomicReference<>();

        FilterChain chain = (req, res) -> seen.set(MDC.get(CorrelationIdFilter.MDC_KEY));
        filter.doFilter(request, response, chain);

        assertThat(seen.get()).isNotNull().hasSize(36);
        assertThat(response.getHeader(CorrelationIdFilter.HEADER)).isEqualTo(seen.get());
        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).as("cleared after the request").isNull();
    }

    @Test
    void honoursASafeInboundId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/cairns");
        request.addHeader(CorrelationIdFilter.HEADER, "edge-proxy-0001");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isEqualTo("edge-proxy-0001");
        });

        assertThat(response.getHeader(CorrelationIdFilter.HEADER)).isEqualTo("edge-proxy-0001");
    }

    @Test
    void replacesUnsafeInboundIds() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/cairns");
        request.addHeader(CorrelationIdFilter.HEADER, "bad id\nwith newline and spaces");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
        });

        assertThat(response.getHeader(CorrelationIdFilter.HEADER))
                .isNotEqualTo("bad id\nwith newline and spaces")
                .hasSize(36);
    }
}
