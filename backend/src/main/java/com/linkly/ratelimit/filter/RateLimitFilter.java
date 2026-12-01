package com.linkly.ratelimit.filter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linkly.auth.security.AuthenticatedUser;
import com.linkly.ratelimit.service.RateLimitDecision;
import com.linkly.ratelimit.service.RateLimitService;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final String REGISTER_PATH = "/auth/register";
    private static final String LOGIN_PATH = "/auth/login";
    private static final String LINK_CREATE_PATH = "/api/links";
    private static final int MAX_LOGIN_BODY_BYTES = 16 * 1024;
    private static final String RATE_LIMIT_DETAIL = "Too many requests. Please retry later.";

    private final RateLimitService rateLimitService;
    private final ObjectMapper objectMapper;

    public RateLimitFilter(RateLimitService rateLimitService, ObjectMapper objectMapper) {
        this.rateLimitService = rateLimitService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            jakarta.servlet.FilterChain filterChain) throws ServletException, IOException {
        if (!"POST".equals(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (REGISTER_PATH.equals(path)) {
            RateLimitDecision decision = rateLimitService.consumeRegister(request.getRemoteAddr());
            if (rejectWhenLimited(decision, response)) {
                return;
            }
        } else if (LOGIN_PATH.equals(path)) {
            ReplayableLoginRequest wrappedRequest = readLoginRequest(request, response);
            if (wrappedRequest == null) {
                return;
            }
            RateLimitDecision decision = rateLimitService.consumeLogin(
                    request.getRemoteAddr(), extractEmail(wrappedRequest.body()));
            if (rejectWhenLimited(decision, response)) {
                return;
            }
            filterChain.doFilter(wrappedRequest, response);
            return;
        } else if (LINK_CREATE_PATH.equals(path)) {
            Long userId = authenticatedUserId();
            if (userId != null) {
                RateLimitDecision decision = rateLimitService.consumeLinkCreate(userId);
                if (rejectWhenLimited(decision, response)) {
                    return;
                }
            }
        }
        filterChain.doFilter(request, response);
    }

    private ReplayableLoginRequest readLoginRequest(
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (request.getContentLengthLong() > MAX_LOGIN_BODY_BYTES) {
            writeProblem(response, HttpStatus.PAYLOAD_TOO_LARGE, "Login request body is too large", null);
            return null;
        }
        byte[] body = request.getInputStream().readNBytes(MAX_LOGIN_BODY_BYTES + 1);
        if (body.length > MAX_LOGIN_BODY_BYTES) {
            writeProblem(response, HttpStatus.PAYLOAD_TOO_LARGE, "Login request body is too large", null);
            return null;
        }
        return new ReplayableLoginRequest(request, body);
    }

    private String extractEmail(byte[] body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode email = root == null ? null : root.get("email");
            return email != null && email.isTextual() ? email.asText() : null;
        } catch (IOException exception) {
            return null;
        }
    }

    private static Long authenticatedUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
            return user.userId();
        }
        return null;
    }

    private boolean rejectWhenLimited(RateLimitDecision decision, HttpServletResponse response)
            throws IOException {
        if (decision.allowed()) {
            return false;
        }
        writeProblem(
                response,
                HttpStatus.TOO_MANY_REQUESTS,
                RATE_LIMIT_DETAIL,
                decision.retryAfterSeconds());
        return true;
    }

    private void writeProblem(
            HttpServletResponse response, HttpStatus status, String detail, Long retryAfterSeconds)
            throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        if (retryAfterSeconds != null) {
            response.setHeader("Retry-After", Long.toString(retryAfterSeconds));
        }
        objectMapper.writeValue(response.getOutputStream(), problem);
    }

    private static final class ReplayableLoginRequest extends HttpServletRequestWrapper {

        private final byte[] body;

        private ReplayableLoginRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        private byte[] body() {
            return body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream input = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return input.read();
                }

                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    if (listener == null) {
                        throw new IllegalArgumentException("ReadListener cannot be null");
                    }
                    try {
                        if (!isFinished()) {
                            listener.onDataAvailable();
                        }
                        if (isFinished()) {
                            listener.onAllDataRead();
                        }
                    } catch (IOException exception) {
                        listener.onError(exception);
                    }
                }
            };
        }

        @Override
        public BufferedReader getReader() throws IOException {
            String encoding = getCharacterEncoding();
            Charset charset = encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding);
            return new BufferedReader(new InputStreamReader(getInputStream(), charset));
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }

        @Override
        public String getHeader(String name) {
            return "Content-Length".equalsIgnoreCase(name)
                    ? Integer.toString(body.length)
                    : super.getHeader(name);
        }

        @Override
        public java.util.Enumeration<String> getHeaders(String name) {
            return "Content-Length".equalsIgnoreCase(name)
                    ? Collections.enumeration(java.util.List.of(Integer.toString(body.length)))
                    : super.getHeaders(name);
        }
    }
}
