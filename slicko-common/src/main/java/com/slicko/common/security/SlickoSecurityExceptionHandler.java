package com.slicko.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.error.ApiError;
import com.slicko.common.error.CorrelationIdFilter;
import com.slicko.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

public class SlickoSecurityExceptionHandler implements AuthenticationEntryPoint, AccessDeniedHandler {
    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Override
    public void commence(HttpServletRequest req, HttpServletResponse res, AuthenticationException ex) throws IOException {
        write(res, req, ErrorCode.UNAUTHENTICATED, "Authentication required or token is invalid");
    }

    @Override
    public void handle(HttpServletRequest req, HttpServletResponse res, AccessDeniedException ex) throws IOException {
        write(res, req, ErrorCode.FORBIDDEN, "Access denied");
    }

    private void write(HttpServletResponse res, HttpServletRequest req, ErrorCode code, String msg) throws IOException {
        ApiError body = new ApiError(Instant.now(), code.status().value(), code.name(), msg,
                req.getRequestURI(), MDC.get(CorrelationIdFilter.MDC_KEY), List.of());
        res.setStatus(code.status().value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.getWriter().write(mapper.writeValueAsString(body));
    }
}