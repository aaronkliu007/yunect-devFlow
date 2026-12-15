package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
import java.util.Optional;
import java.util.List;

/** A successful result means the work item, its description and the receipt were committed together. */
public interface DiscussionDraftCompletion {
    WorkItemId confirm(TrustedRequestContext actor,String sessionId,ProjectRef project,UUID draftId,String title,WorkItemType type,String description);
    Optional<WorkItemId> find(TrustedRequestContext actor,String sessionId,ProjectRef project,UUID draftId);
    record Recovery(WorkItemId workItemId,String conversationId,List<String> messageIds) {
        public Recovery { messageIds=List.copyOf(messageIds); }
    }
    Optional<Recovery> recover(TrustedRequestContext actor,ProjectRef project,UUID draftId);
}
