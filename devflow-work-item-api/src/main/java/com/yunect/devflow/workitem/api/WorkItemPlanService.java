package com.yunect.devflow.workitem.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
public interface WorkItemPlanService {
    WorkItemPlanView plan(TrustedRequestContext actor, ProjectRef project, WorkItemId id);
    WorkItemView updatePlan(TrustedRequestContext actor, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemPlan plan);
    List<WorkItemPlanHistoryEntry> planHistory(TrustedRequestContext actor, ProjectRef project, WorkItemId id);
}
