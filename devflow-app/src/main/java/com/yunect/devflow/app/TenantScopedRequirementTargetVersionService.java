package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementTargetVersionService;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.Objects;
import java.util.UUID;

/** Routes requirement links using the verified tenant and project-owned version port. */
final class TenantScopedRequirementTargetVersionService implements RequirementTargetVersionPort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    private final RequirementReadPort requirements;
    private final ProjectReleaseVersionReadPort versions;
    TenantScopedRequirementTargetVersionService(TenantModuleDataSources sources,ProjectAccessPort access,RequirementReadPort requirements,ProjectReleaseVersionReadPort versions){
        this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.requirements=Objects.requireNonNull(requirements);this.versions=Objects.requireNonNull(versions);
    }
    private RequirementTargetVersionPort delegate(TrustedRequestContext actor,ProjectRef project){
        Objects.requireNonNull(project,"project is required");
        return new RequirementTargetVersionService(sources.require(actor,project.tenantId(),"requirement"),access,requirements,versions);
    }
    @Override public RequirementTargetVersion get(TrustedRequestContext a,ProjectRef p,UUID r){return delegate(a,p).get(a,p,r);}
    @Override public RequirementTargetVersion change(TrustedRequestContext a,ProjectRef p,UUID r,long er,long el,UUID request,UUID target,Long revision){return delegate(a,p).change(a,p,r,er,el,request,target,revision);}
    @Override public RequirementTargetVersionHistoryPage history(TrustedRequestContext a,ProjectRef p,UUID r,Long before,int limit){return delegate(a,p).history(a,p,r,before,limit);}
    @Override public RequirementTargetItemsPage references(TrustedRequestContext a,ProjectRef p,UUID target,UUID after,int limit){return delegate(a,p).references(a,p,target,after,limit);}
}
