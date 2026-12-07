package com.yunect.devflow.baseline.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.math.BigDecimal;
import java.util.*;

/** Project-scoped operations. */
public interface ProjectBaselinePort extends BaselineAdjustmentLookupPort {
    ProjectBaseline get(TrustedRequestContext actor,ProjectRef project);
    ProjectBaseline create(TrustedRequestContext actor,ProjectRef project,UUID id,BigDecimal days,String reference,String note);
    BaselineLedger ledger(TrustedRequestContext actor,ProjectRef project,Long before,int limit);
    boolean containsAdjustment(TrustedRequestContext actor,ProjectRef project,UUID changeId);
    BaselineAdjustment recordConfirmedChange(TrustedRequestContext actor,ProjectRef project,UUID changeId,BigDecimal delta,String approvalReference,String reason);
}
