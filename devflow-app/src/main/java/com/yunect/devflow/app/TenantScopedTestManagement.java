package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.security.api.SubjectRef;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectSubjectEligibilityPort;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.test.api.*;
import com.yunect.devflow.test.internal.TestManagementService;
import org.springframework.beans.factory.ObjectProvider;

/** Selects the test store using the authenticated tenant for every operation. */
final class TenantScopedTestManagement implements TestManagementPort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    private final ProjectSubjectEligibilityPort eligibility;
    private final ObjectProvider<RequirementReadPort> requirements;
    TenantScopedTestManagement(TenantModuleDataSources sources, ProjectAccessPort access, ProjectSubjectEligibilityPort eligibility, ObjectProvider<RequirementReadPort> requirements) {
        this.sources=Objects.requireNonNull(sources); this.access=Objects.requireNonNull(access); this.eligibility=Objects.requireNonNull(eligibility); this.requirements=Objects.requireNonNull(requirements);
    }
    private TestManagementPort delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        return new TestManagementService(sources.require(actor, project.tenantId(), "test-management"), access, (a,p,id,version) -> {
            var port=requirements.getIfAvailable(); if(port==null) throw new IllegalArgumentException("requirement module unavailable"); port.getVersion(a,p,id,version);
        }, eligibility);
    }
    @Override public long publicNumber(TrustedRequestContext actor,ProjectRef project,UUID id) { return delegate(actor, project).publicNumber(actor, project, id); }
    @Override public Map<UUID,Long> publicNumbers(TrustedRequestContext actor,ProjectRef project,List<UUID> ids) { return delegate(actor, project).publicNumbers(actor, project, ids); }
    @Override public UUID findByPublicNumber(TrustedRequestContext actor,ProjectRef project,long number) { return delegate(actor, project).findByPublicNumber(actor, project, number); }
    @Override public TestCaseVersion create(TrustedRequestContext actor, ProjectRef project, UUID id, String title, String steps, String expected, UUID requirementId, Long requirementVersion) { return delegate(actor, project).create(actor, project, id, title, steps, expected, requirementId, requirementVersion); }
    @Override public TestCaseVersion revise(TrustedRequestContext actor, ProjectRef project, UUID id, long previous, String title, String steps, String expected, UUID requirementId, Long requirementVersion) { return delegate(actor, project).revise(actor, project, id, previous, title, steps, expected, requirementId, requirementVersion); }
    @Override public RequirementTestCasePort.Page requirementCases(TrustedRequestContext actor,ProjectRef project,UUID requirementId,UUID after,int limit) { return delegate(actor, project).requirementCases(actor, project, requirementId, after, limit); }
    @Override public RequirementTestCasePort.Summary requirementCaseSummary(TrustedRequestContext actor,ProjectRef project,UUID requirementId,long requirementVersion) { return delegate(actor, project).requirementCaseSummary(actor, project, requirementId, requirementVersion); }
    @Override public RequirementTestCasePort.ReleaseEvidence releaseEvidence(TrustedRequestContext actor,ProjectRef project,UUID releaseId,UUID requirementId,long requirementVersion) { return delegate(actor,project).releaseEvidence(actor,project,releaseId,requirementId,requirementVersion); }
    @Override public RequirementTestCasePort.EvidencePage releaseEvidenceAssignments(TrustedRequestContext actor,ProjectRef project,UUID releaseId,UUID requirementId,long requirementVersion,UUID after,int limit) { return delegate(actor,project).releaseEvidenceAssignments(actor,project,releaseId,requirementId,requirementVersion,after,limit); }
    @Override public TestCaseVersion get(TrustedRequestContext actor, ProjectRef project, UUID id, long version) { return delegate(actor, project).get(actor, project, id, version); }
    @Override public TestCaseSearchPort.Hit findCurrent(TrustedRequestContext actor,ProjectRef project,UUID id) { return delegate(actor, project).findCurrent(actor, project, id); }
    @Override public TestCaseVersion current(TrustedRequestContext actor, ProjectRef project, UUID id) { return delegate(actor, project).current(actor, project, id); }
    @Override public List<TestCaseVersion> list(TrustedRequestContext actor, ProjectRef project) { return delegate(actor, project).list(actor, project); }
    @Override public TestCasePage page(TrustedRequestContext actor, ProjectRef project, UUID after, int limit) { return delegate(actor, project).page(actor, project, after, limit); }
    @Override public TestCasePage page(TrustedRequestContext actor, ProjectRef project, UUID after, int limit, String keyword) { return delegate(actor, project).page(actor, project, after, limit, keyword); }
    @Override public TestCasePage page(TrustedRequestContext actor, ProjectRef project, UUID after, int limit, String keyword, UUID requirementId) { return delegate(actor, project).page(actor, project, after, limit, keyword, requirementId); }
    @Override public TestCasePage page(TrustedRequestContext actor, ProjectRef project, UUID after, int limit, String keyword, UUID requirementId, Long requirementVersion) { return delegate(actor, project).page(actor, project, after, limit, keyword, requirementId, requirementVersion); }
    @Override public TestCaseSearchPort.Page searchCases(TrustedRequestContext actor,ProjectRef project,UUID after,int limit,String keyword) { return delegate(actor, project).searchCases(actor, project, after, limit, keyword); }
    @Override public Map<String,Long> executionCountsWithin(TrustedRequestContext actor,ProjectRef project,java.time.Instant from,java.time.Instant to) { return delegate(actor, project).executionCountsWithin(actor, project, from, to); }
    @Override public Map<String,Long> executionCounts(TrustedRequestContext actor, ProjectRef project) { return delegate(actor, project).executionCounts(actor, project); }
    @Override public Map<String,Long> executionCounts(TrustedRequestContext actor, ProjectRef project, LocalDate from, LocalDate to) { return delegate(actor, project).executionCounts(actor, project, from, to); }
    @Override public Map<String,Long> executionCounts(TrustedRequestContext actor, ProjectRef project, LocalDate from, LocalDate to, UUID planId) { return delegate(actor, project).executionCounts(actor, project, from, to, planId); }
    @Override public PersonalTestExecutionPort.Page recentOwnExecutions(TrustedRequestContext actor,ProjectRef project,int limit) { return delegate(actor, project).recentOwnExecutions(actor, project, limit); }
    @Override public TestHistoryPage<PersonalTestExecutionPort.Entry> myExecutionsPage(TrustedRequestContext actor,ProjectRef project,String before,int limit) { return delegate(actor, project).myExecutionsPage(actor, project, before, limit); }
    @Override public TestHistoryPage<PersonalTestExecutionPort.Entry> myExecutionsPage(TrustedRequestContext actor,ProjectRef project,String before,int limit,String result) { return delegate(actor, project).myExecutionsPage(actor, project, before, limit, result); }
    @Override public TestHistoryPage<PersonalTestExecutionPort.Entry> myExecutionsPage(TrustedRequestContext actor,ProjectRef project,String before,int limit,String result,String keyword) { return delegate(actor, project).myExecutionsPage(actor, project, before, limit, result, keyword); }
    @Override public TestHistoryPage<ProjectExecution> projectExecutions(TrustedRequestContext actor,ProjectRef project,String result,String before,int limit) { return delegate(actor, project).projectExecutions(actor, project, result, before, limit); }
    @Override public TestHistoryPage<ProjectExecution> projectExecutions(TrustedRequestContext actor,ProjectRef project,String result,String before,int limit,LocalDate from,LocalDate to) { return delegate(actor, project).projectExecutions(actor, project, result, before, limit, from, to); }
    @Override public TestHistoryPage<ProjectExecution> projectExecutions(TrustedRequestContext actor,ProjectRef project,String result,String before,int limit,LocalDate from,LocalDate to,UUID planId) { return delegate(actor, project).projectExecutions(actor, project, result, before, limit, from, to, planId); }
    @Override public TestExecution execute(TrustedRequestContext actor, ProjectRef project, UUID id, UUID executionId, long version, String result, String notes) { return delegate(actor, project).execute(actor, project, id, executionId, version, result, notes); }
    @Override public TestExecution getExecution(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID run) { return delegate(actor, project).getExecution(actor, project, caseId, run); }
    @Override public List<TestExecution> executions(TrustedRequestContext actor, ProjectRef project, UUID id) { return delegate(actor, project).executions(actor, project, id); }
    @Override public TestHistoryPage<TestExecution> executionPage(TrustedRequestContext actor, ProjectRef project, UUID id, String before, int limit) { return delegate(actor, project).executionPage(actor, project, id, before, limit); }
    @Override public TestHistoryPage<TestAssignment> assignmentPage(TrustedRequestContext actor, ProjectRef project, UUID caseId, String before, int limit) { return delegate(actor, project).assignmentPage(actor, project, caseId, before, limit); }
    @Override public TestAssignment assign(TrustedRequestContext actor, ProjectRef project, UUID caseId, UUID assignmentId, long version, SubjectRef target, LocalDate dueDate) { return delegate(actor, project).assign(actor, project, caseId, assignmentId, version, target, dueDate); }
    @Override public List<TestAssignment> assignBatch(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID requestId,long version,List<SubjectRef> targets,LocalDate dueDate) { return delegate(actor, project).assignBatch(actor, project, caseId, requestId, version, targets, dueDate); }
    @Override public List<TestAssignment> assignments(TrustedRequestContext actor, ProjectRef project, UUID caseId) { return delegate(actor, project).assignments(actor, project, caseId); }
    @Override public List<TestAssignment> myAssignments(TrustedRequestContext actor, ProjectRef project) { return delegate(actor, project).myAssignments(actor, project); }
    @Override public TestAssignmentPage myAssignmentsPage(TrustedRequestContext actor, ProjectRef project, UUID after, int limit) { return delegate(actor, project).myAssignmentsPage(actor, project, after, limit); }
    @Override public TestAssignment myAssignment(TrustedRequestContext actor, ProjectRef project, UUID id) { return delegate(actor, project).myAssignment(actor, project, id); }
    @Override public void linkReleasePlan(TrustedRequestContext actor,ProjectRef project,UUID version,UUID plan) { delegate(actor,project).linkReleasePlan(actor,project,version,plan); }
    @Override public void unlinkReleasePlan(TrustedRequestContext actor,ProjectRef project,UUID version,UUID plan) { delegate(actor,project).unlinkReleasePlan(actor,project,version,plan); }
    @Override public List<TestPlan> releasePlans(TrustedRequestContext actor,ProjectRef project,UUID version) { return delegate(actor,project).releasePlans(actor,project,version); }
    @Override public TestPlan createPlan(TrustedRequestContext actor, ProjectRef project, UUID id, String title) { return delegate(actor, project).createPlan(actor, project, id, title); }
    @Override public TestPlanPage plans(TrustedRequestContext actor, ProjectRef project, UUID after, int limit) { return delegate(actor, project).plans(actor, project, after, limit); }
    @Override public TestPlanPage plans(TrustedRequestContext actor, ProjectRef project, UUID after, int limit, String keyword, String status) { return delegate(actor, project).plans(actor, project, after, limit, keyword, status); }
    @Override public List<TestPlan> listPlans(TrustedRequestContext actor, ProjectRef project) { return delegate(actor, project).listPlans(actor, project); }
    @Override public TestPlan plan(TrustedRequestContext actor, ProjectRef project, UUID id) { return delegate(actor, project).plan(actor, project, id); }
    @Override public List<TestPlanItem> planCases(TrustedRequestContext actor, ProjectRef project, UUID id) { return delegate(actor, project).planCases(actor, project, id); }
    @Override public List<TestAssignment> planAssignments(TrustedRequestContext actor, ProjectRef project, UUID id) { return delegate(actor, project).planAssignments(actor, project, id); }
    @Override public TestAssignment planAssignment(TrustedRequestContext actor, ProjectRef project, UUID planId, UUID assignmentId) { return delegate(actor, project).planAssignment(actor, project, planId, assignmentId); }
    @Override public TestPlanExecutionSummary planExecutionSummary(TrustedRequestContext actor, ProjectRef project, UUID id) { return delegate(actor, project).planExecutionSummary(actor, project, id); }
    @Override public TestAssignmentPage planAssignmentsPage(TrustedRequestContext actor, ProjectRef project, UUID id, UUID after, int limit) { return delegate(actor, project).planAssignmentsPage(actor, project, id, after, limit); }
    @Override public TestPlan addPlanCase(TrustedRequestContext actor, ProjectRef project, UUID id, UUID caseId, long caseVersion, long expectedVersion) { return delegate(actor, project).addPlanCase(actor, project, id, caseId, caseVersion, expectedVersion); }
    @Override public TestPlan removePlanCase(TrustedRequestContext actor, ProjectRef project, UUID id, UUID caseId, long expectedVersion) { return delegate(actor, project).removePlanCase(actor, project, id, caseId, expectedVersion); }
    @Override public TestPlan updatePlanCaseVersion(TrustedRequestContext actor, ProjectRef project, UUID id, UUID caseId, long previousCaseVersion, long newCaseVersion, long expectedVersion) { return delegate(actor, project).updatePlanCaseVersion(actor, project, id, caseId, previousCaseVersion, newCaseVersion, expectedVersion); }
    @Override public TestPlan dispatchPlanBatch(TrustedRequestContext actor, ProjectRef project, UUID id, UUID requestId, long expectedVersion, java.util.List<SubjectRef> targets, LocalDate dueDate) { return delegate(actor, project).dispatchPlanBatch(actor, project, id, requestId, expectedVersion, targets, dueDate); }
    @Override public TestPlan dispatchPlan(TrustedRequestContext actor, ProjectRef project, UUID id, UUID requestId, long expectedVersion, SubjectRef target, LocalDate dueDate) { return delegate(actor, project).dispatchPlan(actor, project, id, requestId, expectedVersion, target, dueDate); }
    @Override public TestReview requestReview(TrustedRequestContext actor, ProjectRef project, UUID caseId, UUID id, long version, SubjectRef reviewer) { return delegate(actor, project).requestReview(actor, project, caseId, id, version, reviewer); }
    @Override public List<TestReview> requestReviewBatch(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID requestId,long version,List<SubjectRef> reviewers) { return delegate(actor, project).requestReviewBatch(actor, project, caseId, requestId, version, reviewers); }
    @Override public TestReviewPage reviewHistory(TrustedRequestContext actor, ProjectRef project, UUID caseId, UUID after, int limit) { return delegate(actor, project).reviewHistory(actor, project, caseId, after, limit); }
    @Override public TestReviewPage myReviews(TrustedRequestContext actor, ProjectRef project, UUID after, int limit) { return delegate(actor, project).myReviews(actor, project, after, limit); }
    @Override public TestReviewPage myRequestedReviewResults(TrustedRequestContext actor, ProjectRef project, UUID after, int limit) { return delegate(actor, project).myRequestedReviewResults(actor, project, after, limit); }
    @Override public Map<UUID,TestReviewDisposition> myReviewDispositions(TrustedRequestContext actor,ProjectRef project,List<UUID> ids) { return delegate(actor,project).myReviewDispositions(actor,project,ids); }
    @Override public TestReviewDisposition setMyReviewDisposition(TrustedRequestContext actor,ProjectRef project,UUID reviewId,long expectedRevision,boolean handled,UUID requestId) { return delegate(actor,project).setMyReviewDisposition(actor,project,reviewId,expectedRevision,handled,requestId); }
    @Override public TestReview myReview(TrustedRequestContext actor, ProjectRef project, UUID id) { return delegate(actor, project).myReview(actor, project, id); }
    @Override public List<TestReviewTransition> reviewTransitions(TrustedRequestContext actor, ProjectRef project, UUID caseId, UUID reviewId) { return delegate(actor, project).reviewTransitions(actor, project, caseId, reviewId); }
    @Override public TestReview cancelReview(TrustedRequestContext actor, ProjectRef project, UUID id, UUID requestId, String reason) { return delegate(actor, project).cancelReview(actor, project, id, requestId, reason); }
    @Override public TestReview reassignReview(TrustedRequestContext actor, ProjectRef project, UUID id, UUID requestId, UUID newId, SubjectRef target, String reason) { return delegate(actor, project).reassignReview(actor, project, id, requestId, newId, target, reason); }
    @Override public TestReview submitReview(TrustedRequestContext actor, ProjectRef project, UUID id, UUID resultId, String decision, String notes) { return delegate(actor, project).submitReview(actor, project, id, resultId, decision, notes); }
    @Override public List<TestPlanClosure> planClosure(TrustedRequestContext actor, ProjectRef project, UUID id) { return delegate(actor, project).planClosure(actor, project, id); }
    @Override public List<TestPlanCancellation> planCancellations(TrustedRequestContext actor, ProjectRef project, UUID id) { return delegate(actor, project).planCancellations(actor, project, id); }
    @Override public TestPlan cancelPlan(TrustedRequestContext actor, ProjectRef project, UUID id, UUID requestId, long expectedVersion, String reason) { return delegate(actor, project).cancelPlan(actor, project, id, requestId, expectedVersion, reason); }
    @Override public TestPlan completePlan(TrustedRequestContext actor, ProjectRef project, UUID id, UUID requestId, long expectedVersion) { return delegate(actor, project).completePlan(actor, project, id, requestId, expectedVersion); }
    @Override public List<TestAssignmentTransition> assignmentTransitions(TrustedRequestContext actor, ProjectRef project, UUID caseId, UUID assignmentId) { return delegate(actor, project).assignmentTransitions(actor, project, caseId, assignmentId); }
    @Override public TestAssignment cancelAssignment(TrustedRequestContext actor, ProjectRef project, UUID assignmentId, UUID requestId, String reason) { return delegate(actor, project).cancelAssignment(actor, project, assignmentId, requestId, reason); }
    @Override public TestAssignment reassign(TrustedRequestContext actor, ProjectRef project, UUID assignmentId, UUID requestId, UUID newAssignmentId, SubjectRef target, String reason) { return delegate(actor, project).reassign(actor, project, assignmentId, requestId, newAssignmentId, target, reason); }
    @Override public TestAssignment executeAssignment(TrustedRequestContext actor, ProjectRef project, UUID assignmentId, UUID executionId, String result, String notes) { return delegate(actor, project).executeAssignment(actor, project, assignmentId, executionId, result, notes); }
}
