package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectAction;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantBoundaryGuard;
import com.yunect.devflow.security.api.TrustedRequestContext;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class InMemoryProjectAccessService implements ProjectAccessPort {

    private final TenantBoundaryGuard tenantGuard;
    private final Map<GrantKey, Set<ProjectAction>> grants = new ConcurrentHashMap<>();

    public InMemoryProjectAccessService(TenantBoundaryGuard tenantGuard) {
        this.tenantGuard = Objects.requireNonNull(tenantGuard, "tenantGuard must not be null");
    }

    public void grant(SubjectRef subject, ProjectRef project, Set<ProjectAction> actions) {
        Objects.requireNonNull(subject, "subject must not be null");
        Objects.requireNonNull(project, "project must not be null");
        var grantedActions = Set.copyOf(Objects.requireNonNull(actions, "actions must not be null"));
        grants.put(new GrantKey(subject.issuer(), subject.subject(), project), grantedActions);
    }

    public void revoke(SubjectRef subject, ProjectRef project) {
        Objects.requireNonNull(subject, "subject must not be null");
        Objects.requireNonNull(project, "project must not be null");
        grants.remove(new GrantKey(subject.issuer(), subject.subject(), project));
    }

    @Override
    public void requireAccess(TrustedRequestContext context, ProjectRef project, ProjectAction action) {
        Objects.requireNonNull(project, "project must not be null");
        Objects.requireNonNull(action, "action must not be null");
        tenantGuard.requireTenant(context, project.tenantId());

        var subject = context.subject();
        var actions = grants.getOrDefault(
                new GrantKey(subject.issuer(), subject.subject(), project),
                Set.of());
        if (!actions.contains(action)) {
            throw new ProjectAccessDeniedException(
                    "subject %s has no %s grant on project %s"
                            .formatted(subject.subject(), action, project));
        }
    }

    private record GrantKey(String issuer, String subject, ProjectRef project) {
    }
}

