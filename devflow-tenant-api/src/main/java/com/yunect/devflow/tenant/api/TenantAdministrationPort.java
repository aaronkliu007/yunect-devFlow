package com.yunect.devflow.tenant.api;

import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.TrustedRequestContext;

public interface TenantAdministrationPort {
    void requireAdministrator(TrustedRequestContext context, TenantId tenant);
}
