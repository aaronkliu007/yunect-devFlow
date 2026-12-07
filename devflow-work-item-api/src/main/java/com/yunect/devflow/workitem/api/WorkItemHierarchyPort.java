package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDate;
import java.util.UUID;

public interface WorkItemHierarchyPort {
    record ChildCreationReceipt(boolean confirmed, UUID childId) {}
    WorkItemPage roots(TrustedRequestContext actor, ProjectRef project, UUID after, int limit);
    WorkItemParent get(TrustedRequestContext actor, ProjectRef project, WorkItemId id);
    WorkItemView parentDetail(TrustedRequestContext actor, ProjectRef project, WorkItemId id);
    ChildCreationReceipt childCreationReceipt(TrustedRequestContext actor, ProjectRef project, WorkItemId parent, UUID request);
    default WorkItemView createChild(TrustedRequestContext actor, ProjectRef project, WorkItemId parent, long expectedParent, WorkItemId child, UUID request, String title, WorkItemType type) {
        return createChild(actor, project, parent, expectedParent, child, request, title, type, null, null, null, WorkItemPriority.NORMAL);
    }
    default WorkItemView createChild(TrustedRequestContext actor, ProjectRef project, WorkItemId parent, long expectedParent, WorkItemId child, UUID request, String title, WorkItemType type, SubjectRef assignee, LocalDate start, LocalDate due) {
        return createChild(actor, project, parent, expectedParent, child, request, title, type, assignee, start, due, WorkItemPriority.NORMAL);
    }
    WorkItemView createChild(TrustedRequestContext actor, ProjectRef project, WorkItemId parent, long expectedParent, WorkItemId child, UUID request, String title, WorkItemType type, SubjectRef assignee, LocalDate start, LocalDate due, WorkItemPriority priority);
    WorkItemParent change(TrustedRequestContext actor, ProjectRef project, WorkItemId item, long expectedItem, long expectedLink, UUID request, WorkItemId parent);
    WorkItemPage children(TrustedRequestContext actor, ProjectRef project, WorkItemId parent, UUID after, int limit);
    WorkItemHierarchyHistoryPage history(TrustedRequestContext actor, ProjectRef project, WorkItemId item, Long before, int limit);
}
