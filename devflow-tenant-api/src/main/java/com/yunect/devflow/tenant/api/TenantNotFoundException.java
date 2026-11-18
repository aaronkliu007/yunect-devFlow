package com.yunect.devflow.tenant.api;

public final class TenantNotFoundException extends RuntimeException {

    public TenantNotFoundException(String message) {
        super(message);
    }
}
