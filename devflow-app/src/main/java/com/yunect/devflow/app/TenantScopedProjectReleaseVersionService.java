package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectReleaseVersion;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/** Selects project storage only from the authenticated tenant's resource mapping. */
final class TenantScopedProjectReleaseVersionService implements ProjectReleaseVersionService {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    TenantScopedProjectReleaseVersionService(TenantModuleDataSources sources,ProjectAccessPort access) {
        this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);
    }
    private ProjectReleaseVersionService delegate(TrustedRequestContext actor,ProjectRef project) {
        Objects.requireNonNull(project,"project is required");
        return new JdbcProjectReleaseVersion(sources.require(actor,project.tenantId(),"project"),access);
    }
    @Override public ProjectReleaseVersion create(TrustedRequestContext a,ProjectRef p,UUID id,String name,LocalDate date){return delegate(a,p).create(a,p,id,name,date);}
    @Override public ProjectReleaseVersion revise(TrustedRequestContext a,ProjectRef p,UUID id,long expected,UUID request,String name,LocalDate date){return delegate(a,p).revise(a,p,id,expected,request,name,date);}
    @Override public ProjectReleaseVersion transition(TrustedRequestContext a,ProjectRef p,UUID id,long expected,UUID request,String target){return delegate(a,p).transition(a,p,id,expected,request,target);}
    @Override public ProjectReleaseVersion get(TrustedRequestContext a,ProjectRef p,UUID id){return delegate(a,p).get(a,p,id);}
    @Override public ProjectReleaseVersionPage list(TrustedRequestContext a,ProjectRef p,UUID after,int limit){return delegate(a,p).list(a,p,after,limit);}
    @Override public ProjectReleaseVersionHistoryPage history(TrustedRequestContext a,ProjectRef p,UUID id,Long before,int limit){return delegate(a,p).history(a,p,id,before,limit);}
    @Override public <T> T withLockedVersion(TrustedRequestContext a,ProjectRef p,UUID id,Supplier<T> action){return delegate(a,p).withLockedVersion(a,p,id,action);}
}
