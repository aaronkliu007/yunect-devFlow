package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;

public interface WorkItemDetailsService {
    WorkItemDetailsView details(TrustedRequestContext actor, ProjectRef project, WorkItemId id);
    WorkItemView updateDetails(TrustedRequestContext actor, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemDetails details);
    List<WorkItemDetailHistoryEntry> detailHistory(TrustedRequestContext actor, ProjectRef project, WorkItemId id);
}
