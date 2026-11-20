package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;

public interface WorkItemQueryService {
    List<WorkItemView> list(TrustedRequestContext context, ProjectRef project);
    List<WorkItemStatusCount> statusSummary(TrustedRequestContext context, ProjectRef project);
    WorkItemView get(TrustedRequestContext context, ProjectRef project, WorkItemId item);
    WorkItemPage workItemPage(TrustedRequestContext context, ProjectRef project, WorkItemType type, UUID before, int limit);
    WorkItemPage searchWorkItems(TrustedRequestContext context, ProjectRef project, WorkItemFilter filter, UUID before, int limit);
    PersonalWorkPage personalWorkPage(TrustedRequestContext context, ProjectRef project, UUID before, int limit);
    WorkItemPage unfinishedPersonalWork(TrustedRequestContext context, ProjectRef project, UUID before, int limit);
    PersonalWorkPage unfinishedPersonalWorkWithPlans(TrustedRequestContext context, ProjectRef project, UUID before, int limit);
}
