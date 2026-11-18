package com.yunect.devflow.tenant.api;

public final class DuplicateTenantException extends RuntimeException {

    public DuplicateTenantException(String message, Throwable cause) {
        super(message, cause);
    }
}
