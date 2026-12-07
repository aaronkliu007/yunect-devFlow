package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.util.Objects;
import java.util.function.Function;
import javax.sql.DataSource;

/** Evaluates a target user's project rights without authenticating or impersonating that user. */
final class TenantScopedProjectSubjectEligibility implements ProjectSubjectEligibilityPort {
 private final TenantModuleDataSources sources;private final TenantRegistryPort tenants;private final TenantMembershipPort memberships;private final Function<DataSource,ProjectGuestAccessPort> guests;
 TenantScopedProjectSubjectEligibility(TenantModuleDataSources sources,TenantRegistryPort tenants,TenantMembershipPort memberships,Function<DataSource,ProjectGuestAccessPort> guests){this.sources=Objects.requireNonNull(sources);this.tenants=Objects.requireNonNull(tenants);this.memberships=Objects.requireNonNull(memberships);this.guests=Objects.requireNonNull(guests);}
 private ProjectSubjectEligibilityPort evaluator(DataSource source){return new JdbcProjectAccessService(source,new TenantBoundaryGuard(),tenants,memberships,Objects.requireNonNull(guests.apply(source)));}
 @Override public boolean canView(SubjectRef subject,ProjectRef project){return sources.allowsProjectSubject(subject,project,ProjectAction.VIEW,this::evaluator);}
 @Override public boolean canPerform(SubjectRef subject,ProjectRef project,ProjectAction action){return sources.allowsProjectSubject(subject,project,action,this::evaluator);}
}
