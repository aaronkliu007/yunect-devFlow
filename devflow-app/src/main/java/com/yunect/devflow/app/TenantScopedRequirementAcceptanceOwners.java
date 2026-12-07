package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementAcceptanceOwnerService;
import com.yunect.devflow.security.api.*;
import java.util.Objects;
import java.util.UUID;

/** Routes acceptance ownership and personal work to the trusted tenant's requirement store. */
final class TenantScopedRequirementAcceptanceOwners implements RequirementAcceptanceOwnerPort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final RequirementReadPort requirements;private final ProjectSubjectEligibilityPort eligibility;
 TenantScopedRequirementAcceptanceOwners(TenantModuleDataSources sources,ProjectAccessPort access,RequirementReadPort requirements,ProjectSubjectEligibilityPort eligibility){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.requirements=Objects.requireNonNull(requirements);this.eligibility=Objects.requireNonNull(eligibility);}
 private RequirementAcceptanceOwnerPort delegate(TrustedRequestContext actor,ProjectRef project){Objects.requireNonNull(project,"project is required");return new RequirementAcceptanceOwnerService(sources.require(actor,project.tenantId(),"requirement"),access,requirements,eligibility);}
 @Override public RequirementAcceptanceOwner get(TrustedRequestContext actor,ProjectRef project,UUID id){return delegate(actor,project).get(actor,project,id);}
 @Override public RequirementAcceptanceOwner change(TrustedRequestContext actor,ProjectRef project,UUID id,long expectedVersion,long expectedRevision,UUID request,SubjectRef target){return delegate(actor,project).change(actor,project,id,expectedVersion,expectedRevision,request,target);}
 @Override public RequirementAcceptanceOwnerHistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit){return delegate(actor,project).history(actor,project,id,before,limit);}
 @Override public RequirementAcceptanceWorkPage mine(TrustedRequestContext actor,ProjectRef project,UUID after,int limit){return delegate(actor,project).mine(actor,project,after,limit);}
 @Override public RequirementAcceptanceWorkPage.Item mineOne(TrustedRequestContext actor,ProjectRef project,UUID id){return delegate(actor,project).mineOne(actor,project,id);}
}
