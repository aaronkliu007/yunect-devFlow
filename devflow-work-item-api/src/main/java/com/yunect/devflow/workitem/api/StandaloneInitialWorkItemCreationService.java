package com.yunect.devflow.workitem.api;

import com.yunect.devflow.security.api.TrustedRequestContext;

public interface StandaloneInitialWorkItemCreationService {
    WorkItemView createStandaloneWithInitialPlan(TrustedRequestContext actor, WorkItemId id, StandaloneInitialWorkItemPlan initial);
}
