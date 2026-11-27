package com.yunect.devflow.capacity.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDateTime;
import java.util.UUID;
public interface ProjectCapacitySnapshotPolicyPort {
 record Policy(boolean enabled,long revision,String actorIssuer,String actorSubject,LocalDateTime changedAt){}
 Policy get(TrustedRequestContext actor,ProjectRef project);
 Policy save(TrustedRequestContext actor,ProjectRef project,UUID requestId,long expectedRevision,boolean enabled);
}
