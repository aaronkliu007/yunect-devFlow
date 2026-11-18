package com.yunect.devflow.tenant.api;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;

/** Evaluates current membership state; identity lifecycle synchronization remains an integration responsibility. */
public interface TenantMembershipPort {
    boolean isAllowed(SubjectRef subject, TenantId tenant);
}
