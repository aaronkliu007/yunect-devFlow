package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.requirement.api.RequirementTargetVersionPort;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.workitem.api.*;
import java.time.LocalDate;
import java.util.*;

/** Coordinates independently committed public module calls; retries use stable task identifiers. */
final class ManualDecomposition {
    enum Outcome { LINKED, LINK_PENDING, LINK_CONFLICT, CREATE_FAILED, CREATE_CONFLICT, CREATE_REJECTED, ASSIGNEE_UNAVAILABLE, LINKED_SOURCE_CHANGED, SOURCE_CHANGED, LINKED_SOURCE_UNVERIFIED, SOURCE_UNVERIFIED, TARGET_PENDING, TARGET_CONFLICT }
    record TargetSnapshot(long linkRevision, UUID targetId, Long targetRevision) {}
    record Candidate(UUID id, String title, SubjectRef assignee, LocalDate startDate, LocalDate dueDate, boolean planned, WorkItemPriority priority) {
        Candidate(UUID id, String title) { this(id, title, null, null, null, false, WorkItemPriority.NORMAL); }
        Candidate(UUID id, String title, SubjectRef assignee, LocalDate startDate, LocalDate dueDate, boolean planned) { this(id,title,assignee,startDate,dueDate,planned,WorkItemPriority.NORMAL); }
    }
    record ItemResult(UUID id, Outcome outcome) {}
    private final RequirementReadPort requirements;
    private final WorkItemRequirementLinkService links;
    private final InitialWorkItemCreationService initial;
    private final RequirementTargetVersionPort requirementTargets;
    private final WorkItemTargetVersionPort workTargets;
    private final WorkItemQueryService workItems;

    ManualDecomposition(RequirementReadPort requirements, WorkItemRequirementLinkService links, InitialWorkItemCreationService initial) {
        this(requirements, links, initial, null, null, null);
    }
    ManualDecomposition(RequirementReadPort requirements, WorkItemRequirementLinkService links, InitialWorkItemCreationService initial, RequirementTargetVersionPort requirementTargets, WorkItemTargetVersionPort workTargets, WorkItemQueryService workItems) {
        this.requirements = Objects.requireNonNull(requirements); this.links = Objects.requireNonNull(links); this.initial = initial;
        this.requirementTargets = requirementTargets; this.workTargets = workTargets; this.workItems = workItems;
    }
    List<ItemResult> create(TrustedRequestContext actor, ProjectRef project, UUID requirement, long version, List<Candidate> candidates) {
        return create(actor, project, requirement, version, candidates, null);
    }
    List<ItemResult> create(TrustedRequestContext actor, ProjectRef project, UUID requirement, long version, List<Candidate> candidates, TargetSnapshot target) {
        Objects.requireNonNull(actor); Objects.requireNonNull(project); Objects.requireNonNull(requirement);
        if (initial == null) throw new IllegalStateException("source-bound task creation is unavailable");
        if (version < 1 || candidates == null || candidates.isEmpty() || candidates.size() > 50) throw new IllegalArgumentException("invalid requirement version or candidate count");
        if (target != null && (requirementTargets == null || workTargets == null || workItems == null)) throw new IllegalStateException("target version inheritance unavailable");
        if (target != null && (target.linkRevision() < 0 || ((target.targetId() == null) != (target.targetRevision() == null)) || (target.targetRevision() != null && target.targetRevision() < 1))) throw new IllegalArgumentException("invalid target snapshot");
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
            if (target != null && target.targetId() != null) {
                try {
                    var source = requirementTargets.get(actor, project, requirement);
                    if (source.revision() != target.linkRevision() || !Objects.equals(source.targetId(), target.targetId()) || !Objects.equals(source.targetRevision(), target.targetRevision())) {
                        results.add(new ItemResult(candidate.id(), Outcome.TARGET_CONFLICT)); continue;
                    }
                    var existingTarget = workTargets.get(actor, project, id);
                    if (existingTarget.revision() == 0 && existingTarget.targetId() == null) {
                        var current = workItems.get(actor, project, id);
                        var request = UUID.nameUUIDFromBytes(("manual-task-target:" + candidate.id()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        workTargets.change(actor, project, id, current.version(), 0, request, target.targetId(), target.targetRevision());
                    } else if (!Objects.equals(existingTarget.targetId(), target.targetId())) {
                        results.add(new ItemResult(candidate.id(), Outcome.TARGET_CONFLICT)); continue;
                    }
                    var confirmed = requirementTargets.get(actor, project, requirement);
                    if (confirmed.revision() != target.linkRevision() || !Objects.equals(confirmed.targetId(), target.targetId()) || !Objects.equals(confirmed.targetRevision(), target.targetRevision())) {
                        results.add(new ItemResult(candidate.id(), Outcome.TARGET_CONFLICT)); continue;
                    }
                } catch (ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { throw denied; }
                catch (WorkItemOperationConflictException conflict) { results.add(new ItemResult(candidate.id(), Outcome.TARGET_CONFLICT)); continue; }
                catch (RuntimeException failure) { results.add(new ItemResult(candidate.id(), Outcome.TARGET_PENDING)); continue; }
            }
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
