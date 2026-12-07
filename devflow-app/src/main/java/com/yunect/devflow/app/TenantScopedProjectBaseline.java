package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.math.BigDecimal;
import java.util.*;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.baseline.api.*;
import com.yunect.devflow.baseline.internal.JdbcProjectBaseline;

/** Routes project data using the trusted tenant. */
final class TenantScopedProjectBaseline implements ProjectBaselinePort {
    private final TenantModuleDataSources sources;private final ProjectAccessPort access;
    TenantScopedProjectBaseline(TenantModuleDataSources sources,ProjectAccessPort access){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);}
    private ProjectBaselinePort delegate(TrustedRequestContext actor,ProjectRef project){Objects.requireNonNull(project);return new JdbcProjectBaseline(sources.require(actor,project.tenantId(),"baseline"),access);}
    @Override public ProjectBaseline get(TrustedRequestContext actor,ProjectRef project) { return delegate(actor,project).get(actor, project); }
    @Override public ProjectBaseline create(TrustedRequestContext actor,ProjectRef project,UUID id,BigDecimal days,String reference,String note) { return delegate(actor,project).create(actor, project, id, days, reference, note); }
    @Override public BaselineLedger ledger(TrustedRequestContext actor,ProjectRef project,Long before,int limit) { return delegate(actor,project).ledger(actor, project, before, limit); }
    @Override public boolean containsAdjustment(TrustedRequestContext actor,ProjectRef project,UUID changeId) { return delegate(actor,project).containsAdjustment(actor, project, changeId); }
    @Override public BaselineAdjustment recordConfirmedChange(TrustedRequestContext actor,ProjectRef project,UUID changeId,BigDecimal delta,String approvalReference,String reason) { return delegate(actor,project).recordConfirmedChange(actor, project, changeId, delta, approvalReference, reason); }
}
