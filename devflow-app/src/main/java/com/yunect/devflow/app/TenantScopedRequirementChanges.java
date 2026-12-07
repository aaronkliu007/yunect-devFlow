package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.math.BigDecimal;
import java.util.*;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementChangeService;
import com.yunect.devflow.requirement.api.RequirementReadPort;

/** Routes project data using the trusted tenant. */
final class TenantScopedRequirementChanges implements RequirementChangePort {
    private final TenantModuleDataSources sources;private final ProjectAccessPort access;
    private final RequirementReadPort requirements;
    TenantScopedRequirementChanges(TenantModuleDataSources sources,ProjectAccessPort access,RequirementReadPort requirements){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.requirements=Objects.requireNonNull(requirements);}
    private RequirementChangePort delegate(TrustedRequestContext actor,ProjectRef project){Objects.requireNonNull(project);return new RequirementChangeService(sources.require(actor,project.tenantId(),"requirement"),access,requirements);}
    @Override public RequirementChange get(TrustedRequestContext actor,ProjectRef project,UUID id) { return delegate(actor,project).get(actor, project, id); }
    @Override public List<RequirementChange> list(TrustedRequestContext actor,ProjectRef project,UUID requirement) { return delegate(actor,project).list(actor, project, requirement); }
    @Override public RequirementChange create(TrustedRequestContext actor,ProjectRef project,UUID requirement,UUID id,long version,String description,String reference,BigDecimal delta) { return delegate(actor,project).create(actor, project, requirement, id, version, description, reference, delta); }
    @Override public RequirementChange start(TrustedRequestContext actor,ProjectRef project,UUID id) { return delegate(actor,project).start(actor, project, id); }
    @Override public RequirementChange markPosted(TrustedRequestContext actor,ProjectRef project,UUID id) { return delegate(actor,project).markPosted(actor, project, id); }
    @Override public PendingBaselineChangePage pendingBaseline(TrustedRequestContext actor,ProjectRef project,UUID after,int limit) { return delegate(actor,project).pendingBaseline(actor, project, after, limit); }
    @Override public RequirementChange cancel(TrustedRequestContext actor,ProjectRef project,UUID id,UUID request,String reason) { return delegate(actor,project).cancel(actor, project, id, request, reason); }
    @Override public RequirementChange complete(TrustedRequestContext actor,ProjectRef project,UUID id,UUID request,String note) { return delegate(actor,project).complete(actor, project, id, request, note); }
}
