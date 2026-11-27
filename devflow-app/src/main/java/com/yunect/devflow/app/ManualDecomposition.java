package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.workitem.api.*;
import java.time.LocalDate;
import java.util.*;

/** Coordinates independently committed public module calls; retries use stable task identifiers. */
final class ManualDecomposition {
    enum Outcome { LINKED, LINK_PENDING, LINK_CONFLICT, CREATE_FAILED, CREATE_CONFLICT, CREATE_REJECTED, ASSIGNEE_UNAVAILABLE, LINKED_SOURCE_CHANGED, SOURCE_CHANGED, LINKED_SOURCE_UNVERIFIED, SOURCE_UNVERIFIED }
    record Candidate(UUID id, String title, SubjectRef assignee, LocalDate startDate, LocalDate dueDate, boolean planned, WorkItemPriority priority) {
        Candidate(UUID id, String title) { this(id, title, null, null, null, false, WorkItemPriority.NORMAL); }
        Candidate(UUID id, String title, SubjectRef assignee, LocalDate startDate, LocalDate dueDate, boolean planned) { this(id,title,assignee,startDate,dueDate,planned,WorkItemPriority.NORMAL); }
    }
    record ItemResult(UUID id, Outcome outcome) {}
    private final RequirementReadPort requirements;
    private final WorkItemRequirementLinkService links;
    private final InitialWorkItemCreationService initial;

    ManualDecomposition(RequirementReadPort requirements, WorkItemRequirementLinkService links, InitialWorkItemCreationService initial) {
        this.requirements = Objects.requireNonNull(requirements); this.links = Objects.requireNonNull(links); this.initial = initial;
    }
    List<ItemResult> create(TrustedRequestContext actor, ProjectRef project, UUID requirement, long version, List<Candidate> candidates) {
        Objects.requireNonNull(actor); Objects.requireNonNull(project); Objects.requireNonNull(requirement);
        if (initial == null) throw new IllegalStateException("source-bound task creation is unavailable");
        if (version < 1 || candidates == null || candidates.isEmpty() || candidates.size() > 50) throw new IllegalArgumentException("invalid requirement version or candidate count");
        var ids = new HashSet<UUID>();
        for (var candidate : candidates) {
            if (candidate == null || candidate.id() == null || !ids.add(candidate.id()) || candidate.title() == null || candidate.title().isBlank() || candidate.title().strip().length() > 255)
                throw new IllegalArgumentException("invalid or duplicate candidate");
            if (candidate.planned()) {
                new InitialWorkItemPlan(new CreateWorkItemCommand(project, candidate.title()), candidate.assignee(), candidate.startDate(), candidate.dueDate(), requirement, version, candidate.priority());
            }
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
            try { var command = new CreateWorkItemCommand(project, candidate.title()); item = initial.createWithInitialPlan(actor, id, new InitialWorkItemPlan(command, candidate.assignee(), candidate.startDate(), candidate.dueDate(), requirement, version, candidate.priority())); }
            catch (ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { throw denied; }
            catch (WorkItemOperationConflictException conflict) { results.add(new ItemResult(candidate.id(), Outcome.CREATE_CONFLICT)); continue; }
            catch (WorkItemCreationRejectedException rejected) { results.add(new ItemResult(candidate.id(), Outcome.CREATE_REJECTED)); continue; }
            catch (WorkItemAssigneeUnavailableException unavailable) { results.add(new ItemResult(candidate.id(), Outcome.ASSIGNEE_UNAVAILABLE)); continue; }
            catch (RuntimeException failure) { results.add(new ItemResult(candidate.id(), Outcome.CREATE_FAILED)); continue; }
            try {
                var existing = links.requirementLink(actor, project, id);
                if (existing != null) {
                    if (!existing.equals(new WorkItemRequirementLink(requirement, version))) {
                        results.add(new ItemResult(candidate.id(), Outcome.LINK_CONFLICT));
                        continue;
                    }
                } else {
                    // A prior explicit unlink is a later user decision, not an incomplete first link.
                    if (!Objects.requireNonNull(links.requirementLinkHistory(actor, project, id)).isEmpty()) {
                        results.add(new ItemResult(candidate.id(), Outcome.LINK_CONFLICT));
                        continue;
                    }
                    links.linkRequirement(actor, project, id, item.version(), requirement, version);
                }
            } catch (ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { throw denied; }
            catch (WorkItemOperationConflictException conflict) { results.add(new ItemResult(candidate.id(), Outcome.LINK_CONFLICT)); continue; }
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
