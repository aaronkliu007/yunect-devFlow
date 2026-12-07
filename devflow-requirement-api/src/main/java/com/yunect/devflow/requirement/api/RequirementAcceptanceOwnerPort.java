package com.yunect.devflow.requirement.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.UUID;
public interface RequirementAcceptanceOwnerPort {
 RequirementAcceptanceOwner get(TrustedRequestContext actor,ProjectRef project,UUID id);
 RequirementAcceptanceOwner change(TrustedRequestContext actor,ProjectRef project,UUID id,long expectedVersion,long expectedRevision,UUID request,SubjectRef target);
 RequirementAcceptanceOwnerHistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit);
 RequirementAcceptanceWorkPage.Item mineOne(TrustedRequestContext actor,ProjectRef project,UUID id);
 RequirementAcceptanceWorkPage mine(TrustedRequestContext actor,ProjectRef project,UUID after,int limit);
}
