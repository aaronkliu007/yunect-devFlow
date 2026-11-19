package com.yunect.devflow.requirement.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
public interface RequirementAcceptanceOwnerPort {
 RequirementAcceptanceWorkPage.Item mineOne(TrustedRequestContext actor,ProjectRef project,UUID id);
 RequirementAcceptanceWorkPage mine(TrustedRequestContext actor,ProjectRef project,UUID after,int limit);
}
