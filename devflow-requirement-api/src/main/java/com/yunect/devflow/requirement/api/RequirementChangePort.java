package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.math.BigDecimal;
import java.util.*;

/** Project-scoped operations. */
public interface RequirementChangePort extends RequirementChangeReadPort {
    RequirementChange get(TrustedRequestContext actor,ProjectRef project,UUID id);
    List<RequirementChange> list(TrustedRequestContext actor,ProjectRef project,UUID requirement);
    RequirementChange create(TrustedRequestContext actor,ProjectRef project,UUID requirement,UUID id,long version,String description,String reference,BigDecimal delta);
    RequirementChange start(TrustedRequestContext actor,ProjectRef project,UUID id);
    RequirementChange markPosted(TrustedRequestContext actor,ProjectRef project,UUID id);
    PendingBaselineChangePage pendingBaseline(TrustedRequestContext actor,ProjectRef project,UUID after,int limit);
    RequirementChange cancel(TrustedRequestContext actor,ProjectRef project,UUID id,UUID request,String reason);
    RequirementChange complete(TrustedRequestContext actor,ProjectRef project,UUID id,UUID request,String note);
}
