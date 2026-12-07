package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.time.api.TimePeriodLockPort;
import com.yunect.devflow.time.internal.JdbcTimePeriodLock;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Routes period controls to the same tenant store used by time entries. */
final class TenantScopedTimePeriodLock implements TimePeriodLockPort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    TenantScopedTimePeriodLock(TenantModuleDataSources sources,ProjectAccessPort access){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);}
    private JdbcTimePeriodLock delegate(TrustedRequestContext actor,ProjectRef project){Objects.requireNonNull(project);return new JdbcTimePeriodLock(sources.require(actor,project.tenantId(),"time"),access);}
    @Override public State get(TrustedRequestContext c,ProjectRef p){return delegate(c,p).get(c,p);}
    @Override public State getForEntry(TrustedRequestContext c,ProjectRef p){return delegate(c,p).getForEntry(c,p);}
    @Override public long update(TrustedRequestContext c,ProjectRef p,long expected,UUID request,LocalDate date,String reason){return delegate(c,p).update(c,p,expected,request,date,reason);}
    @Override public List<Event> history(TrustedRequestContext c,ProjectRef p,int limit){return delegate(c,p).history(c,p,limit);}
}
