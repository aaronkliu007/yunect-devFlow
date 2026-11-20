package com.yunect.devflow.workitem.api;

import com.yunect.devflow.security.api.TrustedRequestContext;

public interface InitialWorkItemCreationService {
    WorkItemView createWithInitialPlan(TrustedRequestContext actor, WorkItemId id, InitialWorkItemPlan initial);
}
