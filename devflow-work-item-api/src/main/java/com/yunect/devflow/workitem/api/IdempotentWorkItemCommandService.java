package com.yunect.devflow.workitem.api;

import com.yunect.devflow.security.api.TrustedRequestContext;

public interface IdempotentWorkItemCommandService extends WorkItemCommandService {
    WorkItemView create(TrustedRequestContext context, WorkItemId id, CreateWorkItemCommand command);
}
