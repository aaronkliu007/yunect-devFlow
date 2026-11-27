package com.yunect.devflow.baseline.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;

public interface BaselineAdjustmentLookupPort {
    boolean containsAdjustment(TrustedRequestContext context, ProjectRef project, UUID changeId);
}
