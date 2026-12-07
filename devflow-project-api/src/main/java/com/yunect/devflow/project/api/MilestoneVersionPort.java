package com.yunect.devflow.project.api;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;
public interface MilestoneVersionPort {
 record Link(UUID milestoneId, UUID versionId, long revision) { }
 record Event(UUID requestId, UUID versionId, long revision, String actorIssuer, String actorSubject, java.time.LocalDateTime createdAt) { }
 record Summary(UUID milestoneId, UUID versionId, String versionName) { }
 Link get(TrustedRequestContext actor, ProjectRef project, UUID milestone);
 Link change(TrustedRequestContext actor, ProjectRef project, UUID milestone, long expectedRevision, UUID request, UUID version);
 List<Event> history(TrustedRequestContext actor, ProjectRef project, UUID milestone);
 List<Summary> summaries(TrustedRequestContext actor, ProjectRef project, List<UUID> milestones);
}
