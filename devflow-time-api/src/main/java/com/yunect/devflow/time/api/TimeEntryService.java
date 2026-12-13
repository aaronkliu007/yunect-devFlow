package com.yunect.devflow.time.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;
import java.math.BigDecimal;

public interface TimeEntryService {
    /** Complete set of candidates containing any entry by the caller, including voided entries. */
    record PersonalProjectHints(java.util.Set<ProjectRef> projects) {
        public PersonalProjectHints { projects = java.util.Set.copyOf(projects); }
    }
    /** Authorizes every candidate; implementations unable to provide complete hints must fail. */
    default PersonalProjectHints personalProjectHints(TrustedRequestContext context, List<ProjectRef> candidates) {
        throw new UnsupportedOperationException("personal time project hints unavailable");
    }
    TimeEntryView record(TrustedRequestContext context, ProjectRef project, TimeEntryCommand command);
    List<TimeEntryView> mine(TrustedRequestContext context, ProjectRef project);
    TimeEntryView correct(TrustedRequestContext context, ProjectRef project, UUID id, long expectedVersion, TimeEntryCorrection correction);
    TimeEntryView voidEntry(TrustedRequestContext context, ProjectRef project, UUID id, long expectedVersion, String reason);
    TimeEntryView correctProject(TrustedRequestContext context, ProjectRef project, UUID id, String actorIssuer, String actorSubject, long expectedVersion, TimeEntryCorrection correction);
    TimeEntryView voidProject(TrustedRequestContext context, ProjectRef project, UUID id, String actorIssuer, String actorSubject, long expectedVersion, String reason);
    TimeEntryView correctWithRequest(TrustedRequestContext context,ProjectRef project,UUID id,long expectedVersion,TimeEntryCorrection correction,UUID requestId);
    TimeEntryView voidWithRequest(TrustedRequestContext context,ProjectRef project,UUID id,long expectedVersion,String reason,UUID requestId);
    TimeEntryView correctProjectWithRequest(TrustedRequestContext context,ProjectRef project,UUID id,String actorIssuer,String actorSubject,long expectedVersion,TimeEntryCorrection correction,UUID requestId);
    TimeEntryView voidProjectWithRequest(TrustedRequestContext context,ProjectRef project,UUID id,String actorIssuer,String actorSubject,long expectedVersion,String reason,UUID requestId);
    List<TimeEntryHistory> history(TrustedRequestContext context, ProjectRef project, UUID id);
    List<TimeEntryHistory> projectHistory(TrustedRequestContext context, ProjectRef project, UUID id, String actorIssuer, String actorSubject);
    TimeEntryPage myPage(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter, String before, int limit);
    TimeEntryPage projectPage(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter, String before, int limit);
    TimeEntrySummary summary(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter);
    BigDecimal totalHours(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter);
}
