package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.workitem.api.*;
import java.util.*;

/** Coordinates independently committed public module calls; retries use stable task identifiers. */
final class ManualDecomposition {
    enum Outcome { LINKED, LINK_PENDING, LINK_CONFLICT, CREATE_FAILED }
    record Candidate(UUID id, String title) {}
    record ItemResult(UUID id, Outcome outcome) {}
    private final RequirementReadPort requirements;
    private final IdempotentWorkItemCommandService commands;
    private final WorkItemRequirementLinkService links;

    ManualDecomposition(RequirementReadPort requirements, IdempotentWorkItemCommandService commands, WorkItemRequirementLinkService links) {
        this.requirements = Objects.requireNonNull(requirements); this.commands = Objects.requireNonNull(commands); this.links = Objects.requireNonNull(links);
    }
    List<ItemResult> create(TrustedRequestContext actor, ProjectRef project, UUID requirement, long version, List<Candidate> candidates) {
        Objects.requireNonNull(actor); Objects.requireNonNull(project); Objects.requireNonNull(requirement);
        if (version < 1 || candidates == null || candidates.isEmpty() || candidates.size() > 50) throw new IllegalArgumentException("invalid requirement version or candidate count");
        var ids = new HashSet<UUID>();
        for (var candidate : candidates) {
            if (candidate == null || candidate.id() == null || !ids.add(candidate.id()) || candidate.title() == null || candidate.title().isBlank() || candidate.title().strip().length() > 255)
                throw new IllegalArgumentException("invalid or duplicate candidate");
        }
        if (requirements.getCurrent(actor, project, requirement).version() != version) throw new RequirementVersionChangedException();
        var results = new ArrayList<ItemResult>();
        for (var candidate : candidates) {
            var id = new WorkItemId(candidate.id()); WorkItemView item;
            try { item = commands.create(actor, id, new CreateWorkItemCommand(project, candidate.title())); }
            catch (ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { throw denied; }
            catch (RuntimeException failure) { results.add(new ItemResult(candidate.id(), Outcome.CREATE_FAILED)); continue; }
            try {
                var existing = links.requirementLink(actor, project, id);
                if (existing != null) {
                    results.add(new ItemResult(candidate.id(), existing.equals(new WorkItemRequirementLink(requirement, version)) ? Outcome.LINKED : Outcome.LINK_CONFLICT));
                    continue;
                }
                links.linkRequirement(actor, project, id, item.version(), requirement, version);
                results.add(new ItemResult(candidate.id(), Outcome.LINKED));
            } catch (ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { throw denied; }
            catch (RuntimeException failure) { results.add(new ItemResult(candidate.id(), Outcome.LINK_PENDING)); }
        }
        return List.copyOf(results);
    }
}
