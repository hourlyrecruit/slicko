package com.slicko.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingRequestHeaderException;

/**
 * A missing required header (for example the checkout Idempotency-Key) is a client
 * input error. It must return 422 VALIDATION_FAILED, not 500 INTERNAL_ERROR.
 */
class GlobalExceptionHandlerTest {

    static class Sample {
        public void handle(String idempotencyKey) {
        }
    }

    @Test
    void missingHeaderIsAValidationError() throws Exception {
        Method method = Sample.class.getMethod("handle", String.class);
        MissingRequestHeaderException exception =
                new MissingRequestHeaderException("Idempotency-Key", new MethodParameter(method, 0));
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/v1/checkout");

        ResponseEntity<ApiError> response =
                new GlobalExceptionHandler().missingHeader(exception, request);

        assertThat(response.getStatusCode().value()).isEqualTo(422);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("VALIDATION_FAILED");
        assertThat(response.getBody().message()).contains("Idempotency-Key");
    }
}
