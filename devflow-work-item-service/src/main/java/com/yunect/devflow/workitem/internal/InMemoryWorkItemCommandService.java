package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectAction;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.CreateWorkItemCommand;
import com.yunect.devflow.workitem.api.WorkItemCommandService;
import com.yunect.devflow.workitem.api.WorkItemId;
import com.yunect.devflow.workitem.api.WorkItemView;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class InMemoryWorkItemCommandService implements WorkItemCommandService {

    private final ProjectAccessPort projectAccess;
    private final Map<WorkItemId, WorkItemView> workItems = new ConcurrentHashMap<>();

    public InMemoryWorkItemCommandService(ProjectAccessPort projectAccess) {
        this.projectAccess = Objects.requireNonNull(projectAccess, "projectAccess must not be null");
    }

    @Override
    public WorkItemView create(TrustedRequestContext context, CreateWorkItemCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        projectAccess.requireAccess(context, command.project(), ProjectAction.CREATE_WORK_ITEM);

        var created = new WorkItemView(
                new WorkItemId(UUID.randomUUID()),
                command.project(),
                command.title(), com.yunect.devflow.workitem.api.WorkItemStatus.TODO, 1, null, null, command.type());
        workItems.put(created.id(), created);
        return created;
    }
}

