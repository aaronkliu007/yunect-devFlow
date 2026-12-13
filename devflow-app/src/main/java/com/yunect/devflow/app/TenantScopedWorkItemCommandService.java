package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.JdbcWorkItemService;
import java.util.Objects;
import java.util.List;
import java.util.UUID;
import java.math.BigDecimal;

/** Request-bound routing for work item creation; no shared mutable tenant context. */
final class TenantScopedWorkItemCommandService implements IdempotentWorkItemCommandService,
        InitialWorkItemCreationService, StandaloneInitialWorkItemCreationService, WorkItemStatusService,
        WorkItemPlanService, WorkItemDetailsService, WorkItemAssignmentService, WorkItemCommentService, WorkItemRequirementLinkService {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    private final ProjectSubjectEligibilityPort eligibility;
    private final RequirementReferenceVerifier requirements;

    TenantScopedWorkItemCommandService(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectSubjectEligibilityPort eligibility,
            RequirementReferenceVerifier requirements) {
        this.sources = Objects.requireNonNull(sources);
        this.access = Objects.requireNonNull(access);
        this.eligibility = Objects.requireNonNull(eligibility);
        this.requirements = Objects.requireNonNull(requirements);
    }

    private JdbcWorkItemService delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        var workSource = sources.require(actor, project.tenantId(), "work-item");
        return new JdbcWorkItemService(workSource, access, eligibility, requirements);
    }

    @Override public WorkItemView create(TrustedRequestContext actor, CreateWorkItemCommand command) {
        Objects.requireNonNull(command);
        return delegate(actor, command.project()).create(actor, command);
    }
    @Override public WorkItemView create(TrustedRequestContext actor, WorkItemId id, CreateWorkItemCommand command) {
        Objects.requireNonNull(command);
        return delegate(actor, command.project()).create(actor, id, command);
    }
    @Override public WorkItemView createWithDetails(TrustedRequestContext actor, WorkItemId id, CreateWorkItemCommand command, WorkItemDetails details) {
        Objects.requireNonNull(command);
        return delegate(actor, command.project()).createWithDetails(actor, id, command, details);
    }
    @Override public WorkItemView createWithDetails(TrustedRequestContext actor, WorkItemId id, CreateWorkItemCommand command, WorkItemDetails details, WorkItemDetailsService.Severity severity) {
        return delegate(actor, command.project()).createWithDetails(actor,id,command,details,severity);
    }
    @Override public WorkItemView createWithInitialPlan(TrustedRequestContext actor, WorkItemId id, InitialWorkItemPlan initial) {
        Objects.requireNonNull(initial);
        return delegate(actor, initial.command().project()).createWithInitialPlan(actor, id, initial);
    }
    @Override public WorkItemView createStandaloneWithInitialPlan(TrustedRequestContext actor, WorkItemId id, StandaloneInitialWorkItemPlan initial) {
        Objects.requireNonNull(initial);
        return delegate(actor, initial.command().project()).createStandaloneWithInitialPlan(actor, id, initial);
    }
    @Override public WorkItemView transition(TrustedRequestContext c, ProjectRef p, WorkItemId id, long v, WorkItemStatus next) { return delegate(c,p).transition(c,p,id,v,next); }
    @Override public WorkItemView transition(TrustedRequestContext c, ProjectRef p, WorkItemId id, long v, WorkItemStatus next, String reason) { return delegate(c,p).transition(c,p,id,v,next,reason); }
    @Override public WorkItemView transition(TrustedRequestContext c, ProjectRef p, WorkItemId id, long v, WorkItemStatus next, String reason, UUID requestId) { return delegate(c,p).transition(c,p,id,v,next,reason,requestId); }
    @Override public UnknownStatusRepair repairUnknownStatus(TrustedRequestContext c, ProjectRef p, WorkItemId id, long v, String raw, WorkItemStatus next, String reason, UUID requestId) { return delegate(c,p).repairUnknownStatus(c,p,id,v,raw,next,reason,requestId); }
    @Override public UnknownStatusRepairPage unknownStatusRepairHistory(TrustedRequestContext c, ProjectRef p, WorkItemId id, Long before, int limit) { return delegate(c,p).unknownStatusRepairHistory(c,p,id,before,limit); }
    @Override public List<WorkItemHistoryEntry> history(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).history(c,p,id); }
    @Override public List<WorkItemStatusActivity> recentStatusChanges(TrustedRequestContext c, ProjectRef p, int limit) { return delegate(c,p).recentStatusChanges(c,p,limit); }
    @Override public WorkItemView verifyDefect(TrustedRequestContext c, ProjectRef p, WorkItemId id, long v, DefectVerificationResult result, String notes) { return delegate(c,p).verifyDefect(c,p,id,v,result,notes); }
    @Override public List<DefectVerification> defectVerifications(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).defectVerifications(c,p,id); }
    @Override public WorkItemView submitDefectForVerification(TrustedRequestContext c, ProjectRef p, WorkItemId id, long v, SubjectRef reviewer) { return delegate(c,p).submitDefectForVerification(c,p,id,v,reviewer); }
    @Override public WorkItemPlanView plan(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).plan(c,p,id); }
    @Override public WorkItemView updatePlan(TrustedRequestContext c, ProjectRef p, WorkItemId id, long v, WorkItemPlan plan) { return delegate(c,p).updatePlan(c,p,id,v,plan); }
    @Override public List<WorkItemPlanHistoryEntry> planHistory(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).planHistory(c,p,id); }
    @Override public WorkItemEstimateView estimate(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).estimate(c,p,id); }
    @Override public WorkItemView updateEstimate(TrustedRequestContext c, ProjectRef p, WorkItemId id, long v, BigDecimal hours) { return delegate(c,p).updateEstimate(c,p,id,v,hours); }
    @Override public List<WorkItemEstimateHistoryEntry> estimateHistory(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).estimateHistory(c,p,id); }
    @Override public WorkItemDetailsView details(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).details(c,p,id); }
    @Override public WorkItemView updateDetails(TrustedRequestContext c, ProjectRef p, WorkItemId id, long v, WorkItemDetails details) { return delegate(c,p).updateDetails(c,p,id,v,details); }
    @Override public SeverityState severity(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).severity(c,p,id); }
    @Override public SeverityState setSeverity(TrustedRequestContext c, ProjectRef p, WorkItemId id, long v, UUID request, Severity severity) { return delegate(c,p).setSeverity(c,p,id,v,request,severity); }
    @Override public List<SeverityChange> severityHistory(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).severityHistory(c,p,id); }
    @Override public List<WorkItemDetailHistoryEntry> detailHistory(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).detailHistory(c,p,id); }
    @Override public WorkItemView assign(TrustedRequestContext c, ProjectRef p, WorkItemId id, long v, SubjectRef assignee) { return delegate(c,p).assign(c,p,id,v,assignee); }
    @Override public List<WorkItemAssignmentEntry> assignmentHistory(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).assignmentHistory(c,p,id); }
    @Override public WorkItemComment addComment(TrustedRequestContext c, ProjectRef p, WorkItemId id, UUID commentId, String body) { return delegate(c,p).addComment(c,p,id,commentId,body); }
    @Override public List<WorkItemComment> comments(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).comments(c,p,id); }
    @Override public WorkItemCommentPage commentPage(TrustedRequestContext c, ProjectRef p, WorkItemId id, UUID before, int limit) { return delegate(c,p).commentPage(c,p,id,before,limit); }
    @Override public WorkItemView linkRequirement(TrustedRequestContext c, ProjectRef p, WorkItemId id, long version, UUID requirement, long requirementVersion) { return delegate(c,p).linkRequirement(c,p,id,version,requirement,requirementVersion); }
    @Override public WorkItemView unlinkRequirement(TrustedRequestContext c, ProjectRef p, WorkItemId id, long version) { return delegate(c,p).unlinkRequirement(c,p,id,version); }
    @Override public WorkItemRequirementLink requirementLink(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).requirementLink(c,p,id); }
    @Override public List<WorkItemRequirementLinkEvent> requirementLinkHistory(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).requirementLinkHistory(c,p,id); }
    @Override public RequirementWorkItemPage linkedWorkItems(TrustedRequestContext c, ProjectRef p, UUID requirement, UUID after, int limit) { return delegate(c,p).linkedWorkItems(c,p,requirement,after,limit); }
    @Override public RequirementWorkItemPage linkedWorkItems(TrustedRequestContext c, ProjectRef p, UUID requirement, UUID after, int limit, WorkItemStatus status) { return delegate(c,p).linkedWorkItems(c,p,requirement,after,limit,status); }
    @Override public WorkItemRequirementLinkService.Summary linkedWorkSummary(TrustedRequestContext c, ProjectRef p, UUID requirement, long version) { return delegate(c,p).linkedWorkSummary(c,p,requirement,version); }
}
