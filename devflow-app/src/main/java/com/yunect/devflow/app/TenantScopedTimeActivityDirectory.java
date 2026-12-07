package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.time.api.TimeActivityDirectory;
import com.yunect.devflow.time.internal.JdbcTimeActivityDirectory;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Routes project activity configuration to the same tenant store as its time entries. */
final class TenantScopedTimeActivityDirectory implements TimeActivityDirectory {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    TenantScopedTimeActivityDirectory(TenantModuleDataSources sources,ProjectAccessPort access){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);}
    private JdbcTimeActivityDirectory delegate(TrustedRequestContext actor,ProjectRef project){
        Objects.requireNonNull(project,"project is required");
        return new JdbcTimeActivityDirectory(sources.require(actor,project.tenantId(),"time"),access);
    }
    @Override public List<Activity> list(TrustedRequestContext c,ProjectRef p){return delegate(c,p).list(c,p);}
    @Override public Activity create(TrustedRequestContext c,ProjectRef p,UUID id,String name){return delegate(c,p).create(c,p,id,name);}
    @Override public Activity setActive(TrustedRequestContext c,ProjectRef p,UUID id,long version,boolean active){return delegate(c,p).setActive(c,p,id,version,active);}
    @Override public Policy policy(TrustedRequestContext c,ProjectRef p){return delegate(c,p).policy(c,p);}
    @Override public Policy setStrict(TrustedRequestContext c,ProjectRef p,long version,boolean strict){return delegate(c,p).setStrict(c,p,version,strict);}
    @Override public HistoryPage history(TrustedRequestContext c,ProjectRef p,Long before,int limit){return delegate(c,p).history(c,p,before,limit);}
}
