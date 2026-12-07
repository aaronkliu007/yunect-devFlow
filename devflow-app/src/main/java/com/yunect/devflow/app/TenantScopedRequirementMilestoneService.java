package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementMilestoneService;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.Objects;
import java.util.UUID;
final class TenantScopedRequirementMilestoneService implements RequirementMilestonePort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final RequirementReadPort requirements;private final ProjectMilestoneReadPort milestones;
 TenantScopedRequirementMilestoneService(TenantModuleDataSources sources,ProjectAccessPort access,RequirementReadPort requirements,ProjectMilestoneReadPort milestones){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.requirements=Objects.requireNonNull(requirements);this.milestones=Objects.requireNonNull(milestones);}
 private RequirementMilestonePort delegate(TrustedRequestContext a,ProjectRef p){Objects.requireNonNull(p);return new RequirementMilestoneService(sources.require(a,p.tenantId(),"requirement"),access,requirements,milestones);}
 @Override public RequirementMilestone get(TrustedRequestContext a,ProjectRef p,UUID r){return delegate(a,p).get(a,p,r);}
 @Override public RequirementMilestone change(TrustedRequestContext a,ProjectRef p,UUID r,long er,long el,UUID request,UUID target,Long revision){return delegate(a,p).change(a,p,r,er,el,request,target,revision);}
 @Override public RequirementMilestoneHistoryPage history(TrustedRequestContext a,ProjectRef p,UUID r,Long before,int limit){return delegate(a,p).history(a,p,r,before,limit);}
 @Override public RequirementTargetItemsPage references(TrustedRequestContext a,ProjectRef p,UUID target,UUID after,int limit){return delegate(a,p).references(a,p,target,after,limit);}
}
