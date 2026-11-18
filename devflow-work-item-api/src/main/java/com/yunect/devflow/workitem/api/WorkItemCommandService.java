package com.yunect.devflow.workitem.api;

import com.yunect.devflow.security.api.TrustedRequestContext;

public interface WorkItemCommandService {

    WorkItemView create(TrustedRequestContext context, CreateWorkItemCommand command);
}

