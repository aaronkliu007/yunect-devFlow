package com.yunect.devflow.tenant.api;
import com.yunect.devflow.security.api.SubjectRef;
/** Tenant-owned directory; caller must supply an already verified subject. */
public interface TenantMembershipDirectoryPort { TenantChoices choices(SubjectRef subject); }
