package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.time.api.*;
import com.yunect.devflow.time.internal.JdbcTimeEntryService;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Routes every operation to the current tenant's time store; dependencies must also be tenant scoped. */
final class TenantScopedTimeEntryService implements TimeEntryService {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    private final WorkItemQueryService items;
    TenantScopedTimeEntryService(TenantModuleDataSources sources,ProjectAccessPort access,WorkItemQueryService items){
        this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.items=Objects.requireNonNull(items);
    }
    private JdbcTimeEntryService delegate(TrustedRequestContext actor,ProjectRef project){
        Objects.requireNonNull(project,"project is required");
        return new JdbcTimeEntryService(sources.require(actor,project.tenantId(),"time"),access,items);
    }
    @Override public TimeEntryView record(TrustedRequestContext c,ProjectRef p,TimeEntryCommand x){return delegate(c,p).record(c,p,x);}
    @Override public List<TimeEntryView> mine(TrustedRequestContext c,ProjectRef p){return delegate(c,p).mine(c,p);}
    @Override public PersonalProjectHints personalProjectHints(TrustedRequestContext c,List<ProjectRef> projects){
        if(projects==null || projects.isEmpty())throw new IllegalArgumentException("project candidates required");
        return delegate(c,projects.getFirst()).personalProjectHints(c,projects);
    }
    @Override public TimeEntryView correct(TrustedRequestContext c,ProjectRef p,UUID i,long v,TimeEntryCorrection x){return delegate(c,p).correct(c,p,i,v,x);}
    @Override public TimeEntryView voidEntry(TrustedRequestContext c,ProjectRef p,UUID i,long v,String reason){return delegate(c,p).voidEntry(c,p,i,v,reason);}
    @Override public TimeEntryView correctProject(TrustedRequestContext c,ProjectRef p,UUID i,String issuer,String subject,long v,TimeEntryCorrection x){return delegate(c,p).correctProject(c,p,i,issuer,subject,v,x);}
    @Override public TimeEntryView voidProject(TrustedRequestContext c,ProjectRef p,UUID i,String issuer,String subject,long v,String reason){return delegate(c,p).voidProject(c,p,i,issuer,subject,v,reason);}
    @Override public TimeEntryView correctWithRequest(TrustedRequestContext c,ProjectRef p,UUID i,long v,TimeEntryCorrection x,UUID r){return delegate(c,p).correctWithRequest(c,p,i,v,x,r);}
    @Override public TimeEntryView voidWithRequest(TrustedRequestContext c,ProjectRef p,UUID i,long v,String reason,UUID r){return delegate(c,p).voidWithRequest(c,p,i,v,reason,r);}
    @Override public TimeEntryView correctProjectWithRequest(TrustedRequestContext c,ProjectRef p,UUID i,String issuer,String subject,long v,TimeEntryCorrection x,UUID r){return delegate(c,p).correctProjectWithRequest(c,p,i,issuer,subject,v,x,r);}
    @Override public TimeEntryView voidProjectWithRequest(TrustedRequestContext c,ProjectRef p,UUID i,String issuer,String subject,long v,String reason,UUID r){return delegate(c,p).voidProjectWithRequest(c,p,i,issuer,subject,v,reason,r);}
    @Override public List<TimeEntryHistory> history(TrustedRequestContext c,ProjectRef p,UUID i){return delegate(c,p).history(c,p,i);}
    @Override public List<TimeEntryHistory> projectHistory(TrustedRequestContext c,ProjectRef p,UUID i,String issuer,String subject){return delegate(c,p).projectHistory(c,p,i,issuer,subject);}
    @Override public TimeEntryPage myPage(TrustedRequestContext c,ProjectRef p,TimeEntryFilter f,String before,int limit){return delegate(c,p).myPage(c,p,f,before,limit);}
    @Override public TimeEntryPage projectPage(TrustedRequestContext c,ProjectRef p,TimeEntryFilter f,String before,int limit){return delegate(c,p).projectPage(c,p,f,before,limit);}
    @Override public TimeEntrySummary summary(TrustedRequestContext c,ProjectRef p,TimeEntryFilter f){return delegate(c,p).summary(c,p,f);}
    @Override public java.math.BigDecimal totalHours(TrustedRequestContext c,ProjectRef p,TimeEntryFilter f){return delegate(c,p).totalHours(c,p,f);}
}
