package com.yunect.devflow.tenant.api;

import com.yunect.devflow.security.api.TenantId;

import java.util.Optional;

public interface TenantRegistryPort {

    Optional<TenantRecord> findById(TenantId tenantId);
}
