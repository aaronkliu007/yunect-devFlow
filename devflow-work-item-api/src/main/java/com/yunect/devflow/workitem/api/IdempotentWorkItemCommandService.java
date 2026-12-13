package com.yunect.devflow.workitem.api;

import com.yunect.devflow.security.api.TrustedRequestContext;

public interface IdempotentWorkItemCommandService extends WorkItemCommandService {
    WorkItemView create(TrustedRequestContext context, WorkItemId id, CreateWorkItemCommand command);
    default WorkItemView createWithDetails(TrustedRequestContext context, WorkItemId id, CreateWorkItemCommand command, WorkItemDetails details) {
        throw new UnsupportedOperationException("initial details unavailable");
    }
}
