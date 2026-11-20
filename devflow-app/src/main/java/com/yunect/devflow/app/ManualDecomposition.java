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
    enum Outcome { LINKED, LINK_PENDING, LINK_CONFLICT, CREATE_FAILED, LINKED_SOURCE_CHANGED, SOURCE_CHANGED, LINKED_SOURCE_UNVERIFIED, SOURCE_UNVERIFIED }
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
        Outcome stop = null;
        boolean firstCandidate = true;
        for (var candidate : candidates) {
            if (stop != null) { results.add(new ItemResult(candidate.id(), stop)); continue; }
            if (!firstCandidate) {
                try {
                    if (requirements.getCurrent(actor, project, requirement).version() != version) stop = Outcome.SOURCE_CHANGED;
                } catch (ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { throw denied; }
                catch (RuntimeException unavailable) { stop = Outcome.SOURCE_UNVERIFIED; }
                if (stop != null) { results.add(new ItemResult(candidate.id(), stop)); continue; }
            }
            firstCandidate = false;
            var id = new WorkItemId(candidate.id()); WorkItemView item;
            try { item = commands.create(actor, id, new CreateWorkItemCommand(project, candidate.title())); }
            catch (ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { throw denied; }
            catch (RuntimeException failure) { results.add(new ItemResult(candidate.id(), Outcome.CREATE_FAILED)); continue; }
            try {
                var existing = links.requirementLink(actor, project, id);
                if (existing != null) {
                    if (!existing.equals(new WorkItemRequirementLink(requirement, version))) {
                        results.add(new ItemResult(candidate.id(), Outcome.LINK_CONFLICT));
                        continue;
                    }
                } else {
                    links.linkRequirement(actor, project, id, item.version(), requirement, version);
                }
            } catch (ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { throw denied; }
            catch (RuntimeException failure) { results.add(new ItemResult(candidate.id(), Outcome.LINK_PENDING)); continue; }
            try {
                if (requirements.getCurrent(actor, project, requirement).version() != version) {
                    results.add(new ItemResult(candidate.id(), Outcome.LINKED_SOURCE_CHANGED)); stop = Outcome.SOURCE_CHANGED;
                } else results.add(new ItemResult(candidate.id(), Outcome.LINKED));
            } catch (ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { throw denied; }
            catch (RuntimeException failure) { results.add(new ItemResult(candidate.id(), Outcome.LINKED_SOURCE_UNVERIFIED)); stop = Outcome.SOURCE_UNVERIFIED; }
        }
        return List.copyOf(results);
    }
}
