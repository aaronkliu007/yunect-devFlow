package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;

public interface WorkItemQueryService {
    List<WorkItemView> list(TrustedRequestContext context, ProjectRef project);
}
