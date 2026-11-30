package com.civicshield.report.logging;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.FilterChain;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @Test
    void keepsAValidIncomingId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        String id = UUID.randomUUID().toString();
        request.addHeader("X-Correlation-Id", id);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getHeader("X-Correlation-Id")).isEqualTo(id);
        assertThat(CorrelationIdFilter.current(request)).isEqualTo(id);
    }

    @Test
    void replacesAnInvalidIncomingId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Correlation-Id", "not-a-uuid");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String echoed = response.getHeader("X-Correlation-Id");
        assertThat(echoed).isNotEqualTo("not-a-uuid");
        assertThat(UUID.fromString(echoed)).isNotNull();
    }

    @Test
    void putsTheIdInTheLogContextOnlyDuringTheRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        String id = UUID.randomUUID().toString();
        request.addHeader("X-Correlation-Id", id);
        AtomicReference<String> seen = new AtomicReference<>();
        FilterChain chain = (req, res) -> seen.set(MDC.get(CorrelationIdFilter.MDC_KEY));

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(seen.get()).isEqualTo(id);
        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
    }
}