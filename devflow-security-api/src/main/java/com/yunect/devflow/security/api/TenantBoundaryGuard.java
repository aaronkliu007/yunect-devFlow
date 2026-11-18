package com.yunect.devflow.security.api;

public final class TenantBoundaryGuard {

    public TrustedRequestContext requireTenant(TrustedRequestContext context, TenantId resourceTenant) {
        if (context == null) {
            throw new TenantAccessDeniedException("trusted context is required");
        }
        if (!context.subject().active()) {
            throw new TenantAccessDeniedException("subject is inactive");
        }
        if (resourceTenant == null) {
            throw new TenantAccessDeniedException("resource tenant is required");
        }
        if (!context.tenantId().equals(resourceTenant)) {
            throw new TenantAccessDeniedException(
                    "tenant mismatch: trusted=%s resource=%s".formatted(context.tenantId(), resourceTenant));
        }
        return context;
    }
}

