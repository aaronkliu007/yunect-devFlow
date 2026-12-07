package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectMilestone;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

final class TenantScopedProjectMilestoneService implements ProjectMilestoneService {
    private final TenantModuleDataSources sources;private final ProjectAccessPort access;
    TenantScopedProjectMilestoneService(TenantModuleDataSources sources,ProjectAccessPort access){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);}
    private ProjectMilestoneService delegate(TrustedRequestContext actor,ProjectRef project){Objects.requireNonNull(project);return new JdbcProjectMilestone(sources.require(actor,project.tenantId(),"project"),access);}
    @Override public ProjectMilestone get(TrustedRequestContext a,ProjectRef p,UUID id){return delegate(a,p).get(a,p,id);}
    @Override public List<ProjectMilestone> list(TrustedRequestContext a,ProjectRef p){return delegate(a,p).list(a,p);}
    @Override public Page page(TrustedRequestContext a,ProjectRef p,LocalDate d,UUID id,int limit,String filter,LocalDate asOf,String keyword){return delegate(a,p).page(a,p,d,id,limit,filter,asOf,keyword);}
    @Override public ProjectMilestone create(TrustedRequestContext a,ProjectRef p,UUID id,String name,LocalDate date){return delegate(a,p).create(a,p,id,name,date);}
    @Override public ProjectMilestone update(TrustedRequestContext a,ProjectRef p,UUID id,UUID request,long expected,String name,LocalDate date,String status){return delegate(a,p).update(a,p,id,request,expected,name,date,status);}
    @Override public ProjectMilestoneHistory history(TrustedRequestContext a,ProjectRef p,UUID id,Long before,int limit){return delegate(a,p).history(a,p,id,before,limit);}
    @Override public <T>T withLockedMilestone(TrustedRequestContext a,ProjectRef p,UUID id,Supplier<T> action){return delegate(a,p).withLockedMilestone(a,p,id,action);}
}
