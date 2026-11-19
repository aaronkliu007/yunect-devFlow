package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;

public interface WorkItemCommentService {
    WorkItemComment addComment(TrustedRequestContext context, ProjectRef project, WorkItemId item, UUID id, String body);
    List<WorkItemComment> comments(TrustedRequestContext context, ProjectRef project, WorkItemId item);
    WorkItemCommentPage commentPage(TrustedRequestContext context, ProjectRef project, WorkItemId item, UUID before, int limit);
}
