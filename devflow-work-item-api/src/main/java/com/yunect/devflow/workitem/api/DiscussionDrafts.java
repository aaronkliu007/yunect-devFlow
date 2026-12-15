package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Discussion drafts belong to the work-item module and do not grant access to their source. */
public interface DiscussionDrafts {
    record Input(UUID id, ProjectRef project, String text, String conversationId, List<String> messageIds) {
        public Input { if(messageIds!=null)messageIds=List.copyOf(messageIds); }
    }
    record Draft(UUID id, ProjectRef project, String text, String conversationId, List<String> messageIds, Instant expiresAt) {
        public Draft { messageIds=List.copyOf(messageIds); }
    }
    void put(TrustedRequestContext actor, String sessionId, Input input);
    Optional<Draft> find(TrustedRequestContext actor, String sessionId, ProjectRef project, UUID id);
}
