package com.linkly.common.observability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestIdFilterTest {

    private final RequestIdFilter filter = new RequestIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void preservesSafeIncomingIdAndAddsItToTheResponseAndMdc() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/links");
        request.addHeader("X-Request-ID", "browser-request_123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> {
            assertEquals("browser-request_123", MDC.get("requestId"));
            chain.doFilter(servletRequest, servletResponse);
        });

        assertEquals("browser-request_123", response.getHeader("X-Request-ID"));
        assertNull(MDC.get("requestId"));
    }

    @Test
    void replacesUnsafeIncomingIdWithGeneratedUuid() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        request.addHeader("X-Request-ID", "unsafe request id");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String requestId = response.getHeader("X-Request-ID");
        assertTrue(isUuid(requestId));
        assertNull(MDC.get("requestId"));
    }

    @Test
    void clearsMdcWhenTheRequestChainFails() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThrows(
                ServletException.class,
                () -> filter.doFilter(request, response, (servletRequest, servletResponse) -> {
                    assertFalse(MDC.get("requestId").isBlank());
                    throw new ServletException("test failure");
                }));

        assertNull(MDC.get("requestId"));
    }

    @Test
    void logsServerFailuresAndRestoresAnOuterRequestId() throws ServletException, IOException {
        MDC.put("requestId", "outer-request");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/links");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> {
            assertFalse(MDC.get("requestId").isBlank());
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        });

        assertTrue(isUuid(response.getHeader("X-Request-ID")));
        assertEquals("outer-request", MDC.get("requestId"));
    }

    private static boolean isUuid(String value) {
        try {
            UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
