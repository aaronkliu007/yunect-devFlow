package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.time.api.TimeApprovalPort;
import com.yunect.devflow.time.internal.JdbcTimeApproval;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Routes approval and its queue to the same tenant store as the time entry. */
final class TenantScopedTimeApproval implements TimeApprovalPort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    TenantScopedTimeApproval(TenantModuleDataSources sources,ProjectAccessPort access){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);}
    private JdbcTimeApproval delegate(TrustedRequestContext actor,ProjectRef project){Objects.requireNonNull(project);return new JdbcTimeApproval(sources.require(actor,project.tenantId(),"time"),access);}
    @Override public State get(TrustedRequestContext c,ProjectRef p,UUID id,String issuer,String subject){return delegate(c,p).get(c,p,id,issuer,subject);}
    @Override public java.util.Map<UUID,OwnState> ownStates(TrustedRequestContext c,ProjectRef p,List<UUID> ids){return delegate(c,p).ownStates(c,p,ids);}
    @Override public State transition(TrustedRequestContext c,ProjectRef p,UUID id,String issuer,String subject,long version,long expected,UUID request,String action,String reason){return delegate(c,p).transition(c,p,id,issuer,subject,version,expected,request,action,reason);}
    @Override public List<Event> history(TrustedRequestContext c,ProjectRef p,UUID id,String issuer,String subject,int limit){return delegate(c,p).history(c,p,id,issuer,subject,limit);}
    @Override public List<Event> history(TrustedRequestContext c,ProjectRef p,UUID id,String issuer,String subject,int limit,Long before){return delegate(c,p).history(c,p,id,issuer,subject,limit,before);}
    @Override public PendingPage pending(TrustedRequestContext c,ProjectRef p,String after,int limit){return delegate(c,p).pending(c,p,after,limit);}
}
