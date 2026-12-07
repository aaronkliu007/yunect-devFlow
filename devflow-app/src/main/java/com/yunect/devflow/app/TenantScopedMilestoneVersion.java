package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcMilestoneVersion;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Routes milestone and version associations to the owning tenant's project resource. */
final class TenantScopedMilestoneVersion implements MilestoneVersionPort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    private final ProjectMilestoneReadPort milestones;
    private final ProjectReleaseVersionReadPort versions;
    TenantScopedMilestoneVersion(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectMilestoneReadPort milestones, ProjectReleaseVersionReadPort versions) {
        this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);
        this.milestones=Objects.requireNonNull(milestones);this.versions=Objects.requireNonNull(versions);
    }
    private MilestoneVersionPort delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project,"project is required");
        return new JdbcMilestoneVersion(sources.require(actor,project.tenantId(),"project"),access,milestones,versions);
    }
    @Override public Link get(TrustedRequestContext actor,ProjectRef project,UUID milestone) { return delegate(actor,project).get(actor,project,milestone); }
    @Override public Link change(TrustedRequestContext actor,ProjectRef project,UUID milestone,long revision,UUID request,UUID version) { return delegate(actor,project).change(actor,project,milestone,revision,request,version); }
    @Override public List<Event> history(TrustedRequestContext actor,ProjectRef project,UUID milestone) { return delegate(actor,project).history(actor,project,milestone); }
    @Override public List<Summary> summaries(TrustedRequestContext actor,ProjectRef project,List<UUID> milestones) { return delegate(actor,project).summaries(actor,project,milestones); }
}
