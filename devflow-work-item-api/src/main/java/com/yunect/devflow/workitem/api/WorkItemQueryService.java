package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;

public interface WorkItemQueryService {
    List<WorkItemView> list(TrustedRequestContext context, ProjectRef project);
    List<WorkItemStatusCount> statusSummary(TrustedRequestContext context, ProjectRef project);
    default List<WorkItemStatusSummaryEntry> statusSummaryV2(TrustedRequestContext context, ProjectRef project) { throw new UnsupportedOperationException("status summary v2 unavailable"); }
    default List<DefectSeveritySummary> defectSeveritySummary(TrustedRequestContext context, ProjectRef project) { throw new UnsupportedOperationException("defect severity summary unavailable"); }
    default long unassignedUnfinishedCount(TrustedRequestContext context, ProjectRef project) { throw new UnsupportedOperationException("unassigned count unavailable"); }
    default UnknownStatusPage unknownStatusItems(TrustedRequestContext context, ProjectRef project, WorkItemType type, UUID after, int limit) { throw new UnsupportedOperationException("unknown status details unavailable"); }
    default WorkItemPlannedDateSummary plannedDateSummary(TrustedRequestContext context, ProjectRef project, java.time.LocalDate asOf) { throw new UnsupportedOperationException("planned date summary unavailable"); }
    default WorkItemPage plannedDateItems(TrustedRequestContext context, ProjectRef project, java.time.LocalDate asOf, WorkItemType type, String category, UUID after, int limit) { throw new UnsupportedOperationException("planned date details unavailable"); }
    default PlannedWorkItemPage plannedDateItemsWithPlans(TrustedRequestContext context, ProjectRef project, java.time.LocalDate asOf, WorkItemType type, String category, UUID after, int limit) { throw new UnsupportedOperationException("planned date plans unavailable"); }
    WorkItemView get(TrustedRequestContext context, ProjectRef project, WorkItemId item);
    default long publicNumber(TrustedRequestContext context, ProjectRef project, WorkItemId item) { throw new UnsupportedOperationException("work item number unavailable"); }
    default java.util.Map<UUID,Long> publicNumbers(TrustedRequestContext context,ProjectRef project,List<UUID> ids){throw new UnsupportedOperationException("work item numbers unavailable");}
    default WorkItemId findByPublicNumber(TrustedRequestContext context, ProjectRef project, long number) { throw new UnsupportedOperationException("work item number lookup unavailable"); }
    default java.util.Map<UUID,String> titles(TrustedRequestContext context, ProjectRef project, List<UUID> ids) { throw new UnsupportedOperationException("batch titles unavailable"); }
    default java.util.Map<UUID,PlannedWorkItemPage.Entry> batchWithPlans(TrustedRequestContext context, ProjectRef project, List<UUID> ids) { throw new UnsupportedOperationException("batch work items unavailable"); }
    WorkItemPage workItemPage(TrustedRequestContext context, ProjectRef project, WorkItemType type, UUID before, int limit);
    WorkItemPage searchWorkItems(TrustedRequestContext context, ProjectRef project, WorkItemFilter filter, UUID before, int limit);
    PlannedWorkItemPage searchWorkItemsWithPlans(TrustedRequestContext context, ProjectRef project, WorkItemFilter filter, UUID before, int limit);
    /** A tenant-scoped hint for the supplied candidate projects; every returned project is authorized. */
    record PersonalProjectHints(java.util.Set<ProjectRef> projects) {
        public PersonalProjectHints { projects = java.util.Set.copyOf(projects); }
    }
    /** Returns projects with assignments for the caller, after authorizing every candidate for VIEW.
     * An implementation unable to provide a complete hint must fail rather than return a partial set. */
    default PersonalProjectHints personalProjectHints(TrustedRequestContext context, List<ProjectRef> candidates) { throw new UnsupportedOperationException("personal project hints unavailable"); }
    PersonalWorkPage personalWorkPage(TrustedRequestContext context, ProjectRef project, UUID before, int limit);
    default PersonalWorkPage searchPersonalWork(TrustedRequestContext context, ProjectRef project, String keyword, UUID before, int limit) { throw new UnsupportedOperationException("personal work search unavailable"); }
    WorkItemPage unfinishedPersonalWork(TrustedRequestContext context, ProjectRef project, UUID before, int limit);
    PersonalWorkPage unfinishedPersonalWorkWithPlans(TrustedRequestContext context, ProjectRef project, UUID before, int limit);
}
