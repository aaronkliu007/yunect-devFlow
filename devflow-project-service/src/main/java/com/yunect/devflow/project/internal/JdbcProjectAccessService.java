package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.util.Objects;
import java.util.List;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.Collections;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcProjectAccessService implements ProjectAccessPort, ProjectSubjectEligibilityPort {
    private final JdbcTemplate jdbc;
    private final TenantBoundaryGuard tenantGuard;
    private final TenantRegistryPort tenants;
    private final TenantMembershipPort memberships;
    private final ProjectGuestAccessPort guests;
    public JdbcProjectAccessService(DataSource dataSource, TenantBoundaryGuard tenantGuard, TenantRegistryPort tenants, TenantMembershipPort memberships) {
        this(dataSource, tenantGuard, tenants, memberships, (subject, project, action) -> false);
    }
    public JdbcProjectAccessService(DataSource dataSource, TenantBoundaryGuard tenantGuard, TenantRegistryPort tenants, TenantMembershipPort memberships, ProjectGuestAccessPort guests) {
        jdbc = new JdbcTemplate(Objects.requireNonNull(dataSource));
        this.tenantGuard = Objects.requireNonNull(tenantGuard);
        this.tenants = Objects.requireNonNull(tenants);
        this.memberships = Objects.requireNonNull(memberships);
        this.guests = Objects.requireNonNull(guests);
    }
    @Override
    public void requireAccess(TrustedRequestContext context, ProjectRef project, ProjectAction action) {
        Objects.requireNonNull(project); Objects.requireNonNull(action);
        tenantGuard.requireTenant(context, project.tenantId());
        if (!allows(context.subject(), project, action)) throw new ProjectAccessDeniedException("project access denied");
    }
    @Override public void requireAccessAll(TrustedRequestContext context, List<ProjectRef> projects, ProjectAction action) {
        Objects.requireNonNull(projects); Objects.requireNonNull(action);
        if (projects.size()<2 || projects.size()>200 || projects.stream().anyMatch(Objects::isNull)
                || projects.stream().anyMatch(p->!p.tenantId().equals(projects.getFirst().tenantId()))) {
            ProjectAccessPort.super.requireAccessAll(context, projects, action); return;
        }
        for (var project : projects) tenantGuard.requireTenant(context, project.tenantId());
        var tenantId=projects.getFirst().tenantId(); var subject=context.subject();
        var tenant=tenants.findById(tenantId).orElseThrow(()->new ProjectAccessDeniedException("tenant unavailable"));
        if (tenant.status()!=TenantStatus.ACTIVE || !tenant.id().equals(tenantId) || !memberships.isAllowed(subject,tenantId)) {
            ProjectAccessPort.super.requireAccessAll(context, projects, action); return;
        }
        var unique=new HashSet<String>(); projects.forEach(p->unique.add(p.localId()));
        var args=new ArrayList<Object>(); args.add(tenantId.value());args.add(subject.issuer());args.add(subject.subject());args.add(action.name());args.addAll(unique);
        var placeholders=String.join(",",Collections.nCopies(unique.size(),"?"));
        var granted=new HashSet<>(jdbc.queryForList("SELECT project_id FROM project_grants WHERE BINARY tenant_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ? AND BINARY action=BINARY ? AND BINARY project_id IN ("+placeholders+")",String.class,args.toArray()));
        var current=tenants.findById(tenantId).orElseThrow(()->new ProjectAccessDeniedException("tenant unavailable"));
        if (!granted.equals(unique) || !current.id().equals(tenantId) || current.status()!=TenantStatus.ACTIVE || !memberships.isAllowed(subject,tenantId))
            ProjectAccessPort.super.requireAccessAll(context, projects, action);
    }
    @Override public boolean canView(SubjectRef subject, ProjectRef project) {
        return subject != null && subject.active() && project != null && allows(subject, project, ProjectAction.VIEW);
    }
    @Override public boolean canPerform(SubjectRef subject, ProjectRef project, ProjectAction action) {
        return subject != null && subject.active() && project != null && action != null && allows(subject, project, ProjectAction.VIEW) && allows(subject, project, action);
    }
    private boolean allows(SubjectRef subject, ProjectRef project, ProjectAction action) {
        var tenant = tenants.findById(project.tenantId()).orElseThrow(() -> new ProjectAccessDeniedException("tenant unavailable"));
        if (!tenant.id().equals(project.tenantId()) || tenant.status() != TenantStatus.ACTIVE)
            return false;
        if (memberships.isAllowed(subject, project.tenantId())) {
            var count = jdbc.queryForObject("SELECT COUNT(*) FROM project_grants WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ? AND BINARY action=BINARY ?", Integer.class,
                    project.tenantId().value(), project.localId(), subject.issuer(), subject.subject(), action.name());
            if (count != null && count == 1) return true;
        }
        return guests.allows(subject, project, action);
    }
}
