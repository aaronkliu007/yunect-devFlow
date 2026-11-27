package com.yunect.devflow.app;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.yunect.foundation.kernel.error.ApiError;
import org.yunect.foundation.web.ApiResponse;
import org.yunect.foundation.web.RequestContext;
import org.yunect.foundation.web.RequestMetadata;

/** Preserve Spring's method and Allow response before the foundation catch-all. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public final class HttpMethodExceptionHandler {
    private static final ApiError METHOD_NOT_ALLOWED = new ApiError("METHOD_NOT_ALLOWED", "请求方法不允许", 405);

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiResponse<Void>> methodNotAllowed(HttpRequestMethodNotSupportedException exception) {
        String traceId = RequestContext.current().map(RequestMetadata::traceId).orElse("unavailable");
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).headers(exception.getHeaders())
                .body(ApiResponse.failure(METHOD_NOT_ALLOWED, traceId));
    }
}
