package com.yunect.devflow.app;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.web.HttpRequestMethodNotSupportedException;

class HttpMethodExceptionHandlerTest {
    @Test void methodErrorUsesTheCommonResponseAndKeepsAllowedMethods() {
        var response = new HttpMethodExceptionHandler().methodNotAllowed(
                new HttpRequestMethodNotSupportedException("GET", List.of("PUT")));
        assertThat(response.getStatusCode().value()).isEqualTo(405);
        assertThat(response.getHeaders().getAllow()).containsExactly(HttpMethod.PUT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().success()).isFalse();
        assertThat(response.getBody().code()).isEqualTo("METHOD_NOT_ALLOWED");
        assertThat(response.getBody().traceId()).isNotBlank();
    }
}
