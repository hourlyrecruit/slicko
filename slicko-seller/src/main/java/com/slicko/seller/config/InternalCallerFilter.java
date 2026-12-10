package com.slicko.seller.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.error.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Enforces the X-Caller-Service allowlist on /internal/** endpoints (service doc s9). */
@Component
public class InternalCallerFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(InternalCallerFilter.class);
    public static final String HEADER = "X-Caller-Service";
    private static final String PREFIX = "/internal/";

    private final Set<String> allowedCallers;
    private final ObjectMapper objectMapper;

    public InternalCallerFilter(
            @Value("${slicko.internal.allowed-callers:auth-service,catalog-service,inventory-service,order-service,shipping-service}")
            String allowedCallersCsv,
            ObjectMapper objectMapper) {
        this.allowedCallers = Arrays.stream(allowedCallersCsv.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String caller = request.getHeader(HEADER);
        if (caller == null || !allowedCallers.contains(caller)) {
            log.warn("Rejected internal call to {} from caller {}", request.getRequestURI(), caller);
            writeForbidden(request, response);
            return;
        }
        chain.doFilter(request, response);
    }

    private void writeForbidden(HttpServletRequest request, HttpServletResponse response) throws IOException {
        ApiError error = new ApiError(Instant.now(), 403, "CALLER_NOT_ALLOWED",
                "This caller is not allowed on internal endpoints", request.getRequestURI(),
                MDC.get("correlationId"), java.util.List.of());
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), error);
    }
}
