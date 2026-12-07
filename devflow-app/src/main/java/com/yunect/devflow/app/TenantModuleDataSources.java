package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantBoundaryGuard;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.TrustedRequestContext;
import javax.sql.DataSource;
import java.util.Map;
import java.util.Objects;
import java.util.Collections;
import java.util.IdentityHashMap;
import com.yunect.devflow.project.api.ProjectAction;
import com.yunect.devflow.project.api.ProjectGuestAccessPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.project.api.ProjectSubjectEligibilityPort;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.function.Function;
import java.util.List;

/** Explicit resource lookup; callers must first authenticate and verify current membership. */
final class TenantModuleDataSources {
    record Key(TenantId tenant, String module) {
        Key {
            Objects.requireNonNull(tenant, "tenant is required");
            Objects.requireNonNull(module, "module is required");
            if (module.isBlank()) throw new IllegalArgumentException("module is required");
        }
    }

    private final Map<Key, DataSource> sources;
    private final TenantBoundaryGuard guard = new TenantBoundaryGuard();

    /** Checks observed MySQL identities, not grants or physical topology. */
    static TenantModuleDataSources withVerifiedMySqlIdentities(Map<Key, ? extends DataSource> sources) {
        Map<Key, DataSource> snapshot = Map.copyOf(sources);
        MySqlTenantResourceValidator.validate(snapshot);
        return new TenantModuleDataSources(snapshot);
    }

    TenantModuleDataSources(Map<Key, DataSource> sources) {
        this.sources = Map.copyOf(Objects.requireNonNull(sources, "sources are required"));
        var distinct = Collections.newSetFromMap(new IdentityHashMap<DataSource, Boolean>());
        for (DataSource source : this.sources.values()) {
            if (!distinct.add(source)) throw new IllegalArgumentException("data source instance assigned to multiple tenant modules");
        }
    }

    DataSource require(TrustedRequestContext actor, TenantId tenant, String module) {
        guard.requireTenant(actor, tenant);
        DataSource source = sources.get(new Key(tenant, module));
        if (source == null) throw new IllegalStateException("tenant module data source unavailable");
        return source;
    }

    /** Pre-context authorization only: returns a decision, never exposes the tenant resource. */
    boolean allowsProjectGuest(SubjectRef subject, ProjectRef project, ProjectAction action,
                               Function<DataSource, ProjectGuestAccessPort> authorization) {
        if (subject == null || !subject.active() || project == null || action == null) return false;
        var source = sources.get(new Key(project.tenantId(), "project"));
        if (source == null) return false;
        return Objects.requireNonNull(authorization.apply(source), "guest access is required").allows(subject, project, action);
    }

    /** Pre-context subject check returns only a decision; the project resource remains private. */
    boolean allowsProjectSubject(SubjectRef subject, ProjectRef project, ProjectAction action,
                                 Function<DataSource, ProjectSubjectEligibilityPort> authorization) {
        if (subject == null || !subject.active() || project == null || action == null) return false;
        var source = sources.get(new Key(project.tenantId(), "project"));
        if (source == null) return false;
        var evaluator = Objects.requireNonNull(authorization.apply(source), "eligibility evaluator is required");
        return action == ProjectAction.VIEW ? evaluator.canView(subject, project) : evaluator.canPerform(subject, project, action);
    }

    /** Used only by invitation operations which independently verify recipient membership and identity. */
    DataSource projectSourceForInvitation(TenantId owner) {
        var source = sources.get(new Key(owner, "project"));
        if (source == null) throw new IllegalStateException("tenant project data source unavailable");
        return source;
    }

    List<DataSource> projectSourcesForInvitations() {
        return sources.entrySet().stream().filter(entry -> entry.getKey().module().equals("project"))
                .map(Map.Entry::getValue).toList();
    }

    /** Maintenance receives only requirement resources, never other modules' stores. */
    List<DataSource> requirementSourcesForMaintenance() {
        return sources.entrySet().stream().filter(entry -> entry.getKey().module().equals("requirement"))
                .map(Map.Entry::getValue).toList();
    }

    /** Explicit migration command only; callers must validate every module before applying changes. */
    Map<Key, DataSource> resourcesForMigration() { return sources; }

    /** Background code jobs must retain the owner tenant alongside each configured store. */
    Map<TenantId, DataSource> codeSourcesForMaintenance() {
        var result = new java.util.HashMap<TenantId, DataSource>();
        sources.forEach((key, source) -> { if (key.module().equals("code-reference")) result.put(key.tenant(), source); });
        return Map.copyOf(result);
    }

    Map<TenantId, DataSource> capacitySourcesForMaintenance() {
        var result = new java.util.HashMap<TenantId, DataSource>();
        sources.forEach((key, source) -> { if (key.module().equals("capacity")) result.put(key.tenant(), source); });
        return Map.copyOf(result);
    }

    Map<TenantId, DataSource> weeklySourcesForMaintenance() {
        var result = new java.util.HashMap<TenantId, DataSource>();
        sources.forEach((key, source) -> { if (key.module().equals("weekly")) result.put(key.tenant(), source); });
        return Map.copyOf(result);
    }

    /** Untrusted webhook routing only; callers must authenticate the binding within this store. */
    DataSource codeSourceForWebhook(TenantId tenant) {
        var source=sources.get(new Key(tenant,"code-reference"));
        if(source==null)throw new SecurityException("invalid webhook credential");
        return source;
    }
}
