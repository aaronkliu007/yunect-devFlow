package com.yunect.devflow.tenant.api;

import com.yunect.devflow.security.api.TenantId;

public interface TenantRegistryAdminPort {

    TenantRecord register(RegisterTenantCommand command);

    TenantRecord updateStatus(TenantId tenantId, TenantStatus status);
}
