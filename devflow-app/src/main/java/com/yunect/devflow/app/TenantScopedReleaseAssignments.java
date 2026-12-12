package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.release.api.ReleaseAssignmentPort;
import com.yunect.devflow.release.internal.JdbcReleaseAssignments;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

final class TenantScopedReleaseAssignments implements ReleaseAssignmentPort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final ProjectReleaseVersionReadPort versions;private final ProjectSubjectEligibilityPort eligibility;
 TenantScopedReleaseAssignments(TenantModuleDataSources sources,ProjectAccessPort access,ProjectReleaseVersionReadPort versions,ProjectSubjectEligibilityPort eligibility){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.versions=Objects.requireNonNull(versions);this.eligibility=Objects.requireNonNull(eligibility);}
 private ReleaseAssignmentPort delegate(TrustedRequestContext a,ProjectRef p){Objects.requireNonNull(p);return new JdbcReleaseAssignments(sources.require(a,p.tenantId(),"release"),access,versions,eligibility);}
 @Override public Assignment assign(TrustedRequestContext a,ProjectRef p,UUID v,long revision,UUID id,String issuer,String subject,String instructions,String basis,LocalDate due){return delegate(a,p).assign(a,p,v,revision,id,issuer,subject,instructions,basis,due);}
 @Override public Assignment respond(TrustedRequestContext a,ProjectRef p,UUID id,UUID request,String outcome,String rationale){return delegate(a,p).respond(a,p,id,request,outcome,rationale);}
 @Override public Assignment cancel(TrustedRequestContext a,ProjectRef p,UUID id,UUID request){return delegate(a,p).cancel(a,p,id,request);}
 @Override public Assignment get(TrustedRequestContext a,ProjectRef p,UUID id){return delegate(a,p).get(a,p,id);}
 @Override public Page mine(TrustedRequestContext a,ProjectRef p,Long before,int limit){return delegate(a,p).mine(a,p,before,limit);}
 @Override public Page myRequestedResults(TrustedRequestContext a,ProjectRef p,Long before,int limit){return delegate(a,p).myRequestedResults(a,p,before,limit);}
 @Override public java.util.Map<UUID,Disposition> myDispositions(TrustedRequestContext a,ProjectRef p,java.util.List<UUID> ids){return delegate(a,p).myDispositions(a,p,ids);}
 @Override public Disposition setMyDisposition(TrustedRequestContext a,ProjectRef p,UUID id,long revision,boolean handled,UUID request){return delegate(a,p).setMyDisposition(a,p,id,revision,handled,request);}
 @Override public Summary summary(TrustedRequestContext a,ProjectRef p,UUID version){return delegate(a,p).summary(a,p,version);}
 @Override public Page forVersion(TrustedRequestContext a,ProjectRef p,UUID version,Long before,int limit){return delegate(a,p).forVersion(a,p,version,before,limit);}
}
