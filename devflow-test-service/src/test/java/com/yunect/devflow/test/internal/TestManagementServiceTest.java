package com.yunect.devflow.test.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.test.api.TestPlan;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.Set;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class TestManagementServiceTest {
    @Test void releaseEvidenceUsesPlanSnapshotsAndProjectBoundaries() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);
        var user=new SubjectRef("issuer","evidence",true);var tenant=new TenantId("evidence");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var actor=new TrustedRequestContext(user,tenant,"r");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));access.grant(user,other,Set.of(ProjectAction.VIEW));
        var service=new TestManagementService(ds,access,(a,p,id,v)->{},new ProjectSubjectEligibilityPort(){public boolean canView(SubjectRef s,ProjectRef p){return true;}public boolean canPerform(SubjectRef s,ProjectRef p,ProjectAction a){return true;}});var req=UUID.randomUUID();var caseId=UUID.randomUUID();var plan=UUID.randomUUID();var release=UUID.randomUUID();
        service.create(actor,project,caseId,"验收用例","步骤","结果",req,1L);service.createPlan(actor,project,plan,"回归");service.addPlanCase(actor,project,plan,caseId,1,1);service.linkReleasePlan(actor,project,release,plan);
        assertEquals(1,service.releaseEvidence(actor,project,release,req,1).plannedCases());assertEquals(0,service.releaseEvidence(actor,project,release,req,2).plannedCases());
        service.dispatchPlan(actor,project,plan,UUID.randomUUID(),2,user,null);var assignment=service.myAssignments(actor,project).getFirst();assertEquals(1,service.releaseEvidence(actor,project,release,req,1).pending());
        service.executeAssignment(actor,project,assignment.id(),UUID.randomUUID(),"BLOCKED","测试环境不可用");var blocked=service.releaseEvidence(actor,project,release,req,1);assertEquals(1,blocked.pending());assertEquals(1,blocked.blocked());assertEquals(0,blocked.unknown());
        var failedRun=UUID.randomUUID();service.executeAssignment(actor,project,assignment.id(),failedRun,"FAIL","失败");var result=service.releaseEvidence(actor,project,release,req,1);assertEquals(1,result.failed());assertEquals(0,result.passed());assertEquals(0,result.pending());
        var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);jdbc.update("UPDATE test_executions SET result='pass' WHERE id=?",failedRun.toString());var invalid=service.releaseEvidence(actor,project,release,req,1);assertEquals(1,invalid.unknown());assertEquals(0,invalid.passed());jdbc.update("UPDATE test_executions SET result='FAIL' WHERE id=?",failedRun.toString());
        var detail=service.releaseEvidenceAssignments(actor,project,release,req,1,null,1);assertEquals(1,detail.items().size());assertEquals("FAIL",detail.items().getFirst().result());assertEquals("失败",detail.items().getFirst().notes());assertEquals(plan,detail.items().getFirst().planId());assertNull(detail.nextCursor());assertTrue(service.releaseEvidenceAssignments(actor,project,release,req,2,null,10).items().isEmpty());
        var exploratoryRun = UUID.randomUUID();
        service.execute(actor, project, caseId, exploratoryRun, 1, "PASS", "独立执行说明");
        jdbc.update("UPDATE test_assignments SET execution_id=? WHERE id=?", exploratoryRun.toString(), assignment.id().toString());
        var unrelated = service.releaseEvidenceAssignments(actor, project, release, req, 1, null, 10).items().getFirst();
        assertNull(unrelated.executionId());
        assertNull(unrelated.notes());
        assertEquals("UNKNOWN", unrelated.status());
        assertEquals(1, service.releaseEvidence(actor, project, release, req, 1).unknown());
        jdbc.update("UPDATE test_assignments SET execution_id=? WHERE id=?", failedRun.toString(), assignment.id().toString());
        assertEquals(0,service.releaseEvidence(actor,other,release,req,1).plannedCases());assertEquals(0,service.releaseEvidence(actor,other,release,req,1).failed());assertTrue(service.releaseEvidenceAssignments(actor,other,release,req,1,null,10).items().isEmpty());
        service.cancelPlan(actor,project,plan,UUID.randomUUID(),3,"取消发布计划");var afterCancel=service.releaseEvidence(actor,project,release,req,1);assertEquals(0,afterCancel.plannedCases());assertEquals(0,afterCancel.failed());assertTrue(service.releaseEvidenceAssignments(actor,project,release,req,1,null,10).items().isEmpty());
        access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.releaseEvidence(actor,project,release,req,1));
    }
    @Test void searchRejectsAccessRevokedDuringRead() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);
        var tenant=new TenantId("search-revocation");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("issuer","user",true);var actor=new TrustedRequestContext(user,tenant,"r");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));
        new TestManagementService(ds,access,(a,p,id,v)->{}).create(actor,project,UUID.randomUUID(),"隐私用例","步骤","预期",null,null);
        var checks=new java.util.concurrent.atomic.AtomicInteger();ProjectAccessPort revoked=(a,p,action)->{access.requireAccess(a,p,action);if(checks.incrementAndGet()==2)throw new SecurityException("revoked during read");};
        assertThrows(SecurityException.class,()->new TestManagementService(ds,revoked,(a,p,id,v)->{}).searchCases(actor,project,null,10,"隐私"));assertEquals(2,checks.get());
    }
    @Test void requestedReviewResultsAreScopedAndKeepHistoricalVersions() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);
        var tenant=new TenantId("review-results");var project=new ProjectRef(tenant,"p");var otherProject=new ProjectRef(tenant,"other");
        var requester=new SubjectRef("issuer","requester",true);var other=new SubjectRef("issuer","other",true);var reviewer=new SubjectRef("issuer","reviewer",true);
        var actor=new TrustedRequestContext(requester,tenant,"r");var otherActor=new TrustedRequestContext(other,tenant,"o");var reviewerActor=new TrustedRequestContext(reviewer,tenant,"v");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());for(var user:List.of(requester,other))access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));access.grant(reviewer,project,Set.of(ProjectAction.VIEW));access.grant(requester,otherProject,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));access.grant(reviewer,otherProject,Set.of(ProjectAction.VIEW));
        var service=new TestManagementService(ds,access,(a,p,id,v)->{},(s,p)->true);var caseId=UUID.randomUUID();service.create(actor,project,caseId,"用例","步骤","结果",null,null);
        var first=UUID.randomUUID();var second=UUID.randomUUID();var pending=UUID.randomUUID();service.requestReview(actor,project,caseId,first,1,reviewer);service.submitReview(reviewerActor,project,first,UUID.randomUUID(),"CHANGES_REQUESTED","补充边界");
        service.revise(actor,project,caseId,1,"新版","新步骤","结果",null,null);service.requestReview(actor,project,caseId,second,2,reviewer);service.submitReview(reviewerActor,project,second,UUID.randomUUID(),"APPROVED","");service.requestReview(otherActor,project,caseId,pending,2,other);service.submitReview(otherActor,project,pending,UUID.randomUUID(),"APPROVED","");
        var page=service.myRequestedReviewResults(actor,project,null,1);assertEquals(1,page.items().size());assertNotNull(page.nextCursor());var rest=service.myRequestedReviewResults(actor,project,page.nextCursor(),1);assertEquals(1,rest.items().size());assertNull(rest.nextCursor());
        assertEquals(Set.of(first,second),Set.of(page.items().getFirst().id(),rest.items().getFirst().id()));assertEquals(List.of(pending),service.myRequestedReviewResults(otherActor,project,null,10).items().stream().map(r->r.id()).toList());assertTrue(service.myRequestedReviewResults(actor,otherProject,null,10).items().isEmpty());assertTrue(service.myRequestedReviewResults(actor,project,null,10).items().stream().anyMatch(r->r.caseVersion()==1 && r.decision().equals("CHANGES_REQUESTED")));
        assertFalse(service.myReviewDispositions(actor,project,List.of(first)).get(first).handled());assertEquals(0,service.myReviewDispositions(actor,project,List.of(first)).get(first).revision());
        var request=UUID.randomUUID();var handled=service.setMyReviewDisposition(actor,project,first,0,true,request);assertTrue(handled.handled());assertEquals(1,handled.revision());assertEquals(handled,service.setMyReviewDisposition(actor,project,first,0,true,request));assertThrows(TestManagementConflictException.class,()->service.setMyReviewDisposition(actor,project,first,0,false,request));assertThrows(TestManagementConflictException.class,()->service.setMyReviewDisposition(actor,project,first,0,true,UUID.randomUUID()));assertThrows(ProjectAccessDeniedException.class,()->service.setMyReviewDisposition(otherActor,project,first,1,false,UUID.randomUUID()));assertThrows(ProjectAccessDeniedException.class,()->service.myReviewDispositions(otherActor,project,List.of(first)));var reopened=service.setMyReviewDisposition(actor,project,first,1,false,UUID.randomUUID());assertEquals(2,reopened.revision());assertFalse(reopened.handled());assertThrows(TestManagementConflictException.class,()->service.setMyReviewDisposition(actor,project,first,0,true,request));assertFalse(service.myReviewDispositions(actor,project,List.of(first)).get(first).handled());assertEquals("CHANGES_REQUESTED",service.myRequestedReviewResults(actor,project,null,10).items().stream().filter(r->r.id().equals(first)).findFirst().orElseThrow().decision());
        var foreign=new ProjectRef(new TenantId("other-review-tenant"),"p");assertThrows(TenantAccessDeniedException.class,()->service.myRequestedReviewResults(actor,foreign,null,10));assertThrows(TenantAccessDeniedException.class,()->service.myReviewDispositions(actor,foreign,List.of(first)));
        access.revoke(requester,project);assertThrows(ProjectAccessDeniedException.class,()->service.myRequestedReviewResults(actor,project,null,10));
    }
    @Test void releasePlanLinksAreScopedAndIdempotent() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()); TestManagementSchemaMigrator.migrate(ds);
        var user=new SubjectRef("issuer","version-plan",true); var tenant=new TenantId("version-plan"); var project=new ProjectRef(tenant,"p"); var other=new ProjectRef(tenant,"other"); var actor=new TrustedRequestContext(user,tenant,"r");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard()); access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES)); access.grant(user,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));
        var service=new TestManagementService(ds,access,(a,p,id,v)->{}); var plan=UUID.randomUUID(); var version=UUID.randomUUID(); service.createPlan(actor,project,plan,"回归测试");
        service.linkReleasePlan(actor,project,version,plan); service.linkReleasePlan(actor,project,version,plan);
        assertEquals(List.of(plan),service.releasePlans(actor,project,version).stream().map(TestPlan::id).toList());
        var reader=new SubjectRef("issuer","release-reader",true);var readerContext=new TrustedRequestContext(reader,tenant,"reader");access.grant(reader,project,Set.of(ProjectAction.VIEW));
        assertEquals(List.of(plan),service.releasePlans(readerContext,project,version).stream().map(TestPlan::id).toList());
        assertEquals(0,service.planExecutionSummary(readerContext,project,plan).total());
        assertTrue(service.planAssignmentsPage(readerContext,project,plan,null,10).items().isEmpty());
        assertThrows(ProjectAccessDeniedException.class,()->service.unlinkReleasePlan(readerContext,project,version,plan));
        access.revoke(reader,project);assertThrows(ProjectAccessDeniedException.class,()->service.releasePlans(readerContext,project,version));
        assertTrue(service.releasePlans(actor,other,version).isEmpty()); assertThrows(RuntimeException.class,()->service.linkReleasePlan(actor,other,version,plan));
        service.unlinkReleasePlan(actor,project,version,plan); assertTrue(service.releasePlans(actor,project,version).isEmpty());
        access.revoke(user,project); assertThrows(ProjectAccessDeniedException.class,()->service.releasePlans(actor,project,version));
    }
    @Test void rollsBackDefectUnlinkWhenFinalPermissionCheckFails() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);
        var user=new SubjectRef("issuer","unlink-rollback-user",true);var tenant=new TenantId("unlink-rollback");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(user,tenant,"r");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));
        var service=new TestManagementService(ds,access,(a,p,id,v)->{});var caseId=UUID.randomUUID();var execution=UUID.randomUUID();service.create(actor,project,caseId,"case","steps","expected",null,null);service.execute(actor,project,caseId,execution,1,"FAIL","failed");
        var link=UUID.randomUUID();new TestExecutionDefectLinks(ds,access,(a,p,id)->{}).link(actor,project,caseId,execution,link,UUID.randomUUID());
        var calls=new java.util.concurrent.atomic.AtomicInteger();ProjectAccessPort revoked=(a,p,action)->{if(calls.incrementAndGet()==5)throw new ProjectAccessDeniedException("revoked");access.requireAccess(a,p,action);};
        var links=new TestExecutionDefectLinks(ds,revoked,(a,p,id)->{});assertThrows(ProjectAccessDeniedException.class,()->links.unlink(actor,project,caseId,execution,link,UUID.randomUUID(),"wrong link"));
        var count=new org.springframework.jdbc.core.JdbcTemplate(ds).queryForObject("SELECT COUNT(*) FROM test_execution_defect_links WHERE request_id=? AND revoked_at IS NULL",Integer.class,link.toString());assertEquals(1,count);
    }
    @Test void concurrentIdenticalDefectLinksReturnOneConsistentResult() throws Exception {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);
        var user=new SubjectRef("issuer","concurrent-user",true);var tenant=new TenantId("concurrent-link");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(user,tenant,"r");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));
        var service=new TestManagementService(ds,access,(a,p,id,v)->{});var caseId=UUID.randomUUID();var execution=UUID.randomUUID();service.create(actor,project,caseId,"case","steps","expected",null,null);service.execute(actor,project,caseId,execution,1,"FAIL","failed");
        var barrier=new java.util.concurrent.CyclicBarrier(2);var links=new TestExecutionDefectLinks(ds,access,(a,p,id)->{try{barrier.await(10,java.util.concurrent.TimeUnit.SECONDS);}catch(Exception e){throw new IllegalStateException(e);}});
        var request=UUID.randomUUID();var defect=UUID.randomUUID();var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try{var one=pool.submit(()->links.link(actor,project,caseId,execution,request,defect));var two=pool.submit(()->links.link(actor,project,caseId,execution,request,defect));assertEquals(one.get(20,java.util.concurrent.TimeUnit.SECONDS),two.get(20,java.util.concurrent.TimeUnit.SECONDS));}
        finally{pool.shutdownNow();}
        var count=new org.springframework.jdbc.core.JdbcTemplate(ds).queryForObject("SELECT COUNT(*) FROM test_execution_defect_links WHERE request_id=?",Integer.class,request.toString());assertEquals(1,count);
    }
    @Test void rollsBackDefectLinkWhenFinalPermissionCheckFails() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);
        var user=new SubjectRef("issuer","rollback-user",true);var tenant=new TenantId("rollback-test");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(user,tenant,"r");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));
        var service=new TestManagementService(ds,access,(a,p,id,v)->{});var caseId=UUID.randomUUID();var execution=UUID.randomUUID();service.create(actor,project,caseId,"case","steps","expected",null,null);service.execute(actor,project,caseId,execution,1,"FAIL","failed");
        var calls=new java.util.concurrent.atomic.AtomicInteger();ProjectAccessPort revoked=(a,p,action)->{if(calls.incrementAndGet()==5)throw new ProjectAccessDeniedException("revoked");access.requireAccess(a,p,action);};
        var links=new TestExecutionDefectLinks(ds,revoked,(a,p,id)->{});var request=UUID.randomUUID();
        assertThrows(ProjectAccessDeniedException.class,()->links.link(actor,project,caseId,execution,request,UUID.randomUUID()));
        var count=new org.springframework.jdbc.core.JdbcTemplate(ds).queryForObject("SELECT COUNT(*) FROM test_execution_defect_links WHERE request_id=?",Integer.class,request.toString());assertEquals(0,count);
    }
    @Test void malformedExecutionResultsRemainUnknownInCountsAndFilters(){
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var user=new SubjectRef("issuer","case-test",true);var tenant=new TenantId("result-case");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));var service=new TestManagementService(ds,access,(a,p,id,v)->{});var id=UUID.randomUUID();service.create(actor,project,id,"测试","步骤","预期",null,null);var valid=UUID.randomUUID();var invalid=UUID.randomUUID();service.execute(actor,project,id,valid,1,"PASS","");service.execute(actor,project,id,invalid,1,"FAIL","说明");new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE test_executions SET result='pass' WHERE id=?",invalid.toString());var counts=service.executionCounts(actor,project);assertEquals(1L,counts.get("PASS"));assertEquals(1L,counts.get("UNKNOWN"));assertEquals(valid,service.projectExecutions(actor,project,"PASS",null,10).items().getFirst().id());var executionActor=service.projectExecutions(actor,project,"PASS",null,10).items().getFirst();assertEquals("issuer",executionActor.actorIssuer());assertEquals("case-test",executionActor.actorSubject());assertEquals(invalid,service.projectExecutions(actor,project,"UNKNOWN",null,10).items().getFirst().id());assertEquals(1,service.myExecutionsPage(actor,project,null,10,"PASS").items().size());
    }
    @Test void malformedAssignmentAndExecutionDoNotCountAsKnownPlanResults(){
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var user=new SubjectRef("issuer","plan-case",true);var tenant=new TenantId("plan-status-case");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));var eligible=new ProjectSubjectEligibilityPort(){public boolean canView(SubjectRef s,ProjectRef p){return true;}public boolean canPerform(SubjectRef s,ProjectRef p,ProjectAction a){return true;}};var service=new TestManagementService(ds,access,(a,p,id,v)->{},eligible);var caseId=UUID.randomUUID();service.create(actor,project,caseId,"测试","步骤","预期",null,null);var plan=UUID.randomUUID();service.createPlan(actor,project,plan,"测试计划");service.addPlanCase(actor,project,plan,caseId,1,1);service.dispatchPlan(actor,project,plan,UUID.randomUUID(),2,user,null);var assignment=service.myAssignments(actor,project).getFirst();var execution=UUID.randomUUID();service.executeAssignment(actor,project,assignment.id(),execution,"PASS","");var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);jdbc.update("UPDATE test_executions SET result='pass' WHERE id=?",execution.toString());var summary=service.planExecutionSummary(actor,project,plan);assertEquals(0,summary.passed());assertEquals(1,summary.unknown());jdbc.update("UPDATE test_assignments SET status='pending',execution_id=NULL WHERE id=?",assignment.id().toString());summary=service.planExecutionSummary(actor,project,plan);assertEquals(0,summary.pending());assertEquals(1,summary.unknown());assertTrue(service.myAssignments(actor,project).isEmpty());assertTrue(service.myAssignmentsPage(actor,project,null,10).items().isEmpty());
    }
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("tests_test").withUsername("tests_test").withPassword("test_password");
    @Test void personalExecutionPagesUseSubjectAndProjectBoundCursors(){var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var tenant=new TenantId("history-pages");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"q");var alice=new SubjectRef("issuer","alice",true);var bob=new SubjectRef("issuer","bob",true);var a=new TrustedRequestContext(alice,tenant,"r");var b=new TrustedRequestContext(bob,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());for(var user:List.of(alice,bob))for(var p:List.of(project,other))access.grant(user,p,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));var service=new TestManagementService(ds,access,(x,y,z,v)->{});var id=UUID.randomUUID();service.create(a,project,id,"测试","步骤","预期",null,null);service.execute(a,project,id,UUID.randomUUID(),1,"PASS","");service.execute(a,project,id,UUID.randomUUID(),1,"FAIL","失败");var first=service.myExecutionsPage(a,project,null,1);assertEquals(1,first.items().size());assertNotNull(first.nextCursor());var second=service.myExecutionsPage(a,project,first.nextCursor(),1);assertEquals(1,second.items().size());assertNull(second.nextCursor());assertNotEquals(first.items().getFirst().id(),second.items().getFirst().id());assertThrows(IllegalArgumentException.class,()->service.myExecutionsPage(b,project,first.nextCursor(),1));assertThrows(IllegalArgumentException.class,()->service.myExecutionsPage(a,other,first.nextCursor(),1));var number=service.publicNumber(a,project,id);assertEquals(1,service.myExecutionsPage(a,project,null,50,"FAIL","CASE-"+number).items().size());assertEquals(1,service.myExecutionsPage(a,project,null,50,"PASS","测试").items().size());assertTrue(service.myExecutionsPage(a,project,null,50,"ALL","无此用例").items().isEmpty());assertThrows(IllegalArgumentException.class,()->service.myExecutionsPage(a,project,first.nextCursor(),50,"ALL","无此用例"));var failed=service.myExecutionsPage(a,project,null,50,"FAIL");assertEquals(1,failed.items().size());assertEquals("FAIL",failed.items().getFirst().result());assertNull(failed.nextCursor());assertThrows(IllegalArgumentException.class,()->service.myExecutionsPage(a,project,null,50,"OTHER"));var passing=service.myExecutionsPage(a,project,null,50,"PASS");assertThrows(IllegalArgumentException.class,()->service.myExecutionsPage(a,project,passing.items().getFirst().executedAt()+"|"+passing.items().getFirst().id(),50,"FAIL"));access.revoke(alice,project);assertThrows(ProjectAccessDeniedException.class,()->service.myExecutionsPage(a,project,null,1));}
    @Test void recentOwnExecutionsAreBoundedAndRespectIdentityAndProject(){var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var tenant=new TenantId("own-history");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"q");var alice=new SubjectRef("issuer","alice",true);var bob=new SubjectRef("issuer","bob",true);var otherIssuer=new SubjectRef("other","alice",true);var a=new TrustedRequestContext(alice,tenant,"r");var b=new TrustedRequestContext(bob,tenant,"r");var c=new TrustedRequestContext(otherIssuer,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());for(var user:List.of(alice,bob,otherIssuer)){access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));access.grant(user,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));}var service=new TestManagementService(ds,access,(x,y,z,v)->{});var caseId=UUID.randomUUID();var otherCase=UUID.randomUUID();service.create(a,project,caseId,"第一版","步骤","预期",null,null);service.execute(a,project,caseId,UUID.randomUUID(),1,"PASS","");service.revise(a,project,caseId,1,"第二版","步骤","预期",null,null);service.execute(a,project,caseId,UUID.randomUUID(),2,"FAIL","说明");service.execute(b,project,caseId,UUID.randomUUID(),2,"PASS","");service.execute(c,project,caseId,UUID.randomUUID(),2,"PASS","");service.create(a,other,otherCase,"别的项目","步骤","预期",null,null);service.execute(a,other,otherCase,UUID.randomUUID(),1,"PASS","");var page=service.recentOwnExecutions(a,project,1);assertEquals(1,page.items().size());assertTrue(page.hasMore());var all=service.recentOwnExecutions(a,project,10);assertEquals(2,all.items().size());assertEquals(Set.of("第一版","第二版"),all.items().stream().map(x->x.caseTitle()).collect(java.util.stream.Collectors.toSet()));assertEquals(1,service.recentOwnExecutions(b,project,10).items().size());assertEquals(1,service.recentOwnExecutions(c,project,10).items().size());access.revoke(alice,project);assertThrows(ProjectAccessDeniedException.class,()->service.recentOwnExecutions(a,project,10));}
    @Test void linkedCasePreservesMissingRequirementVersionAsUnknown(){
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var user=new SubjectRef("issuer","legacy-case",true);var tenant=new TenantId("legacy-case");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));var service=new TestManagementService(ds,access,(a,p,id,v)->{});var requirement=UUID.randomUUID();var id=UUID.randomUUID();service.create(actor,project,id,"历史用例","步骤","预期",requirement,1L);new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE test_case_versions SET requirement_version=NULL WHERE case_id=? AND version=1",id.toString());assertNull(service.requirementCases(actor,project,requirement,null,10).items().getFirst().requirementVersion());assertEquals(1,service.requirementCaseSummary(actor,project,requirement,3).unknownVersion());access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.requirementCases(actor,project,requirement,null,10));
    }
    @Test void requirementCasesUseCurrentCaseVersionAndProjectBoundary() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var user=new SubjectRef("issuer","requirement-cases",true);var tenant=new TenantId("requirement-cases");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));access.grant(user,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));var service=new TestManagementService(ds,access,(a,p,id,v)->{});var requirement=UUID.randomUUID();var different=UUID.randomUUID();UUID a=UUID.fromString("10000000-0000-0000-0000-000000000001"),b=UUID.fromString("10000000-0000-0000-0000-000000000002"),c=UUID.fromString("10000000-0000-0000-0000-000000000003"),foreign=UUID.fromString("10000000-0000-0000-0000-000000000004");service.create(actor,project,a,"用例一","步骤","预期",requirement,1L);service.create(actor,project,b,"已移除关联","步骤","预期",requirement,1L);service.revise(actor,project,b,1,"已移除关联","步骤","预期",different,1L);service.create(actor,project,c,"用例三","步骤","预期",requirement,2L);service.create(actor,other,foreign,"其他项目","步骤","预期",requirement,1L);var number=service.publicNumber(actor,project,a);assertEquals(number,service.publicNumbers(actor,project,List.of(a,foreign)).get(a).longValue());assertFalse(service.publicNumbers(actor,project,List.of(a,foreign)).containsKey(foreign));assertTrue(service.searchCases(actor,project,null,100,"CASE-"+number).items().stream().anyMatch(hit->hit.id().equals(a)));assertTrue(service.page(actor,project,null,100,"CASE-"+number).items().stream().anyMatch(hit->hit.id().equals(a)));var fragment=String.format("%05d",number).substring(1);assertTrue(service.searchCases(actor,project,null,100,fragment).items().stream().anyMatch(hit->hit.id().equals(a)));assertTrue(service.page(actor,project,null,100,fragment).items().stream().anyMatch(hit->hit.id().equals(a)));assertTrue(service.searchCases(actor,other,null,100,"CASE-"+String.format("%05d",number)).items().isEmpty());new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE test_case_heads SET public_number=123456 WHERE id=?",a.toString());assertTrue(service.searchCases(actor,project,null,100,"2345").items().stream().anyMatch(hit->hit.id().equals(a)));assertTrue(service.page(actor,project,null,100,"case-123456").items().stream().anyMatch(hit->hit.id().equals(a)));assertTrue(service.searchCases(actor,other,null,100,"123456").items().isEmpty());
        var first=service.requirementCases(actor,project,requirement,null,1);assertEquals(a,first.items().getFirst().id());assertEquals(1L,first.items().getFirst().requirementVersion());assertEquals(a,first.nextCursor());var next=service.requirementCases(actor,project,requirement,first.nextCursor(),1);assertEquals(c,next.items().getFirst().id());assertEquals(2L,next.items().getFirst().requirementVersion());assertNull(next.nextCursor());assertThrows(IllegalArgumentException.class,()->service.requirementCases(actor,project,requirement,b,1));assertThrows(IllegalArgumentException.class,()->service.requirementCases(actor,project,requirement,foreign,1));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.requirementCases(actor,project,requirement,null,1));
    }
    @Test void planCancellationIsAuditedIdempotentAndCannotDiscardPendingTests() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var user=new SubjectRef("issuer","plan-cancel",true);var tenant=new TenantId("cancel-plan");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));var service=new TestManagementService(ds,access,(a,p,id,v)->{},new ProjectSubjectEligibilityPort(){public boolean canView(SubjectRef s,ProjectRef p){return true;}public boolean canPerform(SubjectRef s,ProjectRef p,ProjectAction a){return true;}});
        var draft=UUID.randomUUID();var request=UUID.randomUUID();service.createPlan(actor,project,draft,"误建计划");var cancelled=service.cancelPlan(actor,project,draft,request,1,"计划重复");assertEquals("CANCELLED",cancelled.status());assertEquals(cancelled,service.cancelPlan(actor,project,draft,request,1,"计划重复"));assertEquals("计划重复",service.planCancellations(actor,project,draft).getFirst().reason());assertThrows(TestManagementConflictException.class,()->service.cancelPlan(actor,project,draft,request,1,"不同原因"));assertThrows(TestManagementConflictException.class,()->service.dispatchPlan(actor,project,draft,UUID.randomUUID(),2,user,null));
        var active=UUID.randomUUID();var item=UUID.randomUUID();service.create(actor,project,item,"测试","步骤","结果",null,null);service.createPlan(actor,project,active,"进行中计划");service.addPlanCase(actor,project,active,item,1,1);service.dispatchPlan(actor,project,active,UUID.randomUUID(),2,user,null);var cancelRequest=UUID.randomUUID();assertThrows(TestManagementConflictException.class,()->service.cancelPlan(actor,project,active,cancelRequest,3,"范围取消"));assertEquals("ACTIVE",service.plan(actor,project,active).status());var task=service.myAssignments(actor,project).getFirst();assertEquals(task.id(),service.planAssignment(actor,project,active,task.id()).id());assertThrows(TestManagementConflictException.class,()->service.planAssignment(actor,project,draft,task.id()));service.cancelAssignment(actor,project,task.id(),UUID.randomUUID(),"计划中止");assertEquals("CANCELLED",service.cancelPlan(actor,project,active,cancelRequest,3,"范围取消").status());assertEquals(1,service.planCancellations(actor,project,active).size());access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.planCancellations(actor,project,active));
    }
    @Test void planSearchFiltersEntireProjectBeforePaginationAndRequiresAccess() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var user=new SubjectRef("issuer","search-plan",true);var tenant=new TenantId("plan-search");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));access.grant(user,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));var service=new TestManagementService(ds,access,(a,p,id,v)->{});
        UUID a=UUID.fromString("00000000-0000-0000-0000-000000000001"),b=UUID.fromString("00000000-0000-0000-0000-000000000002"),c=UUID.fromString("00000000-0000-0000-0000-000000000003"),foreign=UUID.fromString("00000000-0000-0000-0000-000000000004");service.createPlan(actor,project,a,"回归 100% 一");service.createPlan(actor,project,b,"回归 100x 二");service.createPlan(actor,project,c,"回归 100% 三");service.createPlan(actor,other,foreign,"回归 100% 其他");
        var first=service.plans(actor,project,null,1,"100%","DRAFT");assertEquals(a,first.items().getFirst().id());assertEquals(a,first.nextCursor());var second=service.plans(actor,project,first.nextCursor(),1,"100%","DRAFT");assertEquals(c,second.items().getFirst().id());assertNull(second.nextCursor());assertThrows(IllegalArgumentException.class,()->service.plans(actor,project,b,1,"100%","DRAFT"));assertThrows(IllegalArgumentException.class,()->service.plans(actor,project,foreign,1,"100%","DRAFT"));assertThrows(IllegalArgumentException.class,()->service.plans(actor,project,null,1,null,"OTHER"));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.plans(actor,project,null,1,"100%","DRAFT"));
    }
    @Test void executionPlanFilterUsesActualDispatchLinksAndRejectsForeignPlans() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var user=new SubjectRef("issuer","plan-metrics",true);var tenant=new TenantId("plan-metrics");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));access.grant(user,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));var service=new TestManagementService(ds,access,(a,p,id,v)->{});var caseId=UUID.randomUUID();service.create(actor,project,caseId,"测试","步骤","预期",null,null);var plan=UUID.randomUUID();var otherPlan=UUID.randomUUID();var emptyPlan=UUID.randomUUID();service.createPlan(actor,project,emptyPlan,"空计划");service.createPlan(actor,project,plan,"本项目计划");service.createPlan(actor,other,otherPlan,"其他项目计划");var one=UUID.randomUUID();var two=UUID.randomUUID();var direct=UUID.randomUUID();service.execute(actor,project,caseId,one,1,"PASS","");service.execute(actor,project,caseId,two,1,"FAIL","失败");service.execute(actor,project,caseId,direct,1,"PASS","");var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);var assignment=UUID.randomUUID();jdbc.update("INSERT INTO test_assignments VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",assignment.toString(),caseId.toString(),1,"issuer","plan-metrics","issuer","plan-metrics",null,"COMPLETED",one.toString());jdbc.update("INSERT INTO test_plan_assignment_links VALUES (?,?)",plan.toString(),assignment.toString());jdbc.update("INSERT INTO test_assignment_execution_links VALUES (?,?)",one.toString(),assignment.toString());jdbc.update("INSERT INTO test_assignment_execution_links VALUES (?,?)",two.toString(),assignment.toString());
        var counts=service.executionCounts(actor,project,null,null,plan);assertEquals(1L,counts.get("PASS"));assertEquals(1L,counts.get("FAIL"));var page=service.projectExecutions(actor,project,"ALL",null,1,null,null,plan);assertNotNull(page.nextCursor());assertEquals(1,service.projectExecutions(actor,project,"ALL",page.nextCursor(),1,null,null,plan).items().size());assertThrows(IllegalArgumentException.class,()->service.projectExecutions(actor,project,"ALL",page.nextCursor(),1,null,null,emptyPlan));assertEquals(3L,service.executionCounts(actor,project,null,null,null).values().stream().mapToLong(Long::longValue).sum());assertThrows(TestManagementConflictException.class,()->service.executionCounts(actor,project,null,null,otherPlan));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.executionCounts(actor,project,null,null,plan));
    }
    @Test void intervalCountsUseExactUtcBoundariesAndIdentifyUnknownResults() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var user=new SubjectRef("issuer","interval",true);var tenant=new TenantId("interval");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));var service=new TestManagementService(ds,access,(a,p,id,v)->{});var caseId=UUID.randomUUID();service.create(actor,project,caseId,"测试","步骤","预期",null,null);
        var included=UUID.randomUUID();var unknown=UUID.randomUUID();var excluded=UUID.randomUUID();service.execute(actor,project,caseId,included,1,"PASS","");service.execute(actor,project,caseId,unknown,1,"FAIL","失败");service.execute(actor,project,caseId,excluded,1,"PASS","");var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);jdbc.update("UPDATE test_executions SET executed_at=? WHERE id=?",java.time.LocalDateTime.parse("2026-11-15T16:00:00"),included.toString());jdbc.update("UPDATE test_executions SET executed_at=?,result='fail' WHERE id=?",java.time.LocalDateTime.parse("2026-11-22T15:59:59"),unknown.toString());jdbc.update("UPDATE test_executions SET executed_at=? WHERE id=?",java.time.LocalDateTime.parse("2026-11-22T16:00:00"),excluded.toString());
        var from=java.time.Instant.parse("2026-11-15T16:00:00Z");var to=java.time.Instant.parse("2026-11-22T16:00:00Z");var counts=service.executionCountsWithin(actor,project,from,to);assertEquals(1,counts.get("PASS"));assertEquals(1,counts.get("UNKNOWN"));assertEquals(2,counts.values().stream().mapToLong(Long::longValue).sum());access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.executionCountsWithin(actor,project,from,to));
    }
    @Test void executionDateRangeMatchesSummaryAndCursorScope() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);
        var user=new SubjectRef("issuer","date-range",true);var tenant=new TenantId("date-range");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));var service=new TestManagementService(ds,access,(a,p,id,v)->{});var caseId=UUID.randomUUID();service.create(actor,project,caseId,"测试","步骤","预期",null,null);
        var first=UUID.randomUUID();var second=UUID.randomUUID();var outside=UUID.randomUUID();service.execute(actor,project,caseId,first,1,"PASS","");service.execute(actor,project,caseId,second,1,"FAIL","失败");service.execute(actor,project,caseId,outside,1,"PASS","");var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);jdbc.update("UPDATE test_executions SET executed_at=? WHERE id=?",java.sql.Timestamp.valueOf("2026-11-20 00:00:00"),first.toString());jdbc.update("UPDATE test_executions SET executed_at=? WHERE id=?",java.sql.Timestamp.valueOf("2026-11-20 23:59:59"),second.toString());jdbc.update("UPDATE test_executions SET executed_at=? WHERE id=?",java.sql.Timestamp.valueOf("2026-11-21 00:00:00"),outside.toString());
        var day=java.time.LocalDate.parse("2026-11-20");var summary=service.executionCounts(actor,project,day,day);assertEquals(1L,summary.get("PASS"));assertEquals(1L,summary.get("FAIL"));var page=service.projectExecutions(actor,project,"ALL",null,1,day,day);assertEquals(second,page.items().getFirst().id());assertEquals(first,service.projectExecutions(actor,project,"ALL",page.nextCursor(),1,day,day).items().getFirst().id());assertThrows(IllegalArgumentException.class,()->service.projectExecutions(actor,project,"ALL",page.nextCursor(),1,day.plusDays(1),day.plusDays(1)));assertThrows(IllegalArgumentException.class,()->service.executionCounts(actor,project,day.plusDays(1),day));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.executionCounts(actor,project,day,day));
    }
    @Test void executionSummaryCountsRecordsWithinProjectAndRechecksView() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var user=new SubjectRef("issuer","summary",true);var tenant=new TenantId("summary");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));access.grant(user,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));var tests=new TestManagementService(ds,access,(a,p,id,v)->{});var caseId=UUID.randomUUID();var foreign=UUID.randomUUID();tests.create(actor,project,caseId,"测试","步骤","预期",null,null);tests.create(actor,other,foreign,"其他","步骤","预期",null,null);tests.execute(actor,project,caseId,UUID.randomUUID(),1,"PASS","");tests.execute(actor,project,caseId,UUID.randomUUID(),1,"FAIL","失败");tests.execute(actor,project,caseId,UUID.randomUUID(),1,"FAIL","重试失败");tests.execute(actor,other,foreign,UUID.randomUUID(),1,"PASS","");var page=tests.projectExecutions(actor,project,"FAIL",null,1);assertEquals(1,page.items().size());assertNotNull(page.nextCursor());var more=tests.projectExecutions(actor,project,"FAIL",page.nextCursor(),1);assertEquals(1,more.items().size());assertNull(more.nextCursor());assertThrows(IllegalArgumentException.class,()->tests.projectExecutions(actor,other,"FAIL",page.nextCursor(),1));var summary=tests.executionCounts(actor,project);assertEquals(1L,summary.get("PASS"));assertEquals(2L,summary.get("FAIL"));assertEquals(3,summary.values().stream().mapToLong(Long::longValue).sum());access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->tests.projectExecutions(actor,project,"ALL",null,10));assertThrows(ProjectAccessDeniedException.class,()->tests.executionCounts(actor,project));
    }
    @Test void searchesCurrentCaseTitlesWithPaginationAndProjectPermission() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var user=new SubjectRef("issuer","case-search",true);var tenant=new TenantId("case-search");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));access.grant(user,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));var tests=new TestManagementService(ds,access,(a,p,id,v)->{});var first=UUID.fromString("00000000-0000-0000-0000-000000000001");var second=UUID.fromString("00000000-0000-0000-0000-000000000002");var foreign=UUID.fromString("00000000-0000-0000-0000-000000000003");tests.create(actor,project,first,"登录 100%","隐藏步骤","隐藏预期",null,null);tests.create(actor,project,second,"登录校验","步骤","预期",null,null);tests.create(actor,other,foreign,"登录其他项目","步骤","预期",null,null);tests.revise(actor,project,second,1,"登录失败校验","步骤","预期",null,null);
        var caseNumber=tests.publicNumber(actor,project,first);
        assertEquals(first,tests.searchCases(actor,project,null,10,"CASE-000000"+caseNumber).items().getFirst().id());
        assertEquals(first,tests.searchCases(actor,project,null,10,"000000"+caseNumber).items().getFirst().id());
        var page=tests.searchCases(actor,project,null,1,"登录");assertEquals(first,page.items().getFirst().id());assertEquals(first,page.nextCursor());var next=tests.searchCases(actor,project,page.nextCursor(),1,"登录");assertEquals(second,next.items().getFirst().id());assertEquals(2,next.items().getFirst().version());assertNull(next.nextCursor());assertEquals(1,tests.searchCases(actor,project,null,10,"100%").items().size());assertTrue(tests.searchCases(actor,project,null,10,"_").items().isEmpty());assertThrows(IllegalArgumentException.class,()->tests.searchCases(actor,project,null,10," "));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->tests.searchCases(actor,project,null,10,"登录"));
    }
    @Test void caseBatchAssignmentIsAtomicAndRetriesTheSameRequest() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var manager=new SubjectRef("issuer","case-batch-manager",true);var one=new SubjectRef("issuer","case-batch-one",true);var two=new SubjectRef("issuer","case-batch-two",true);var denied=new SubjectRef("issuer","case-batch-denied",true);var tenant=new TenantId("case-batch");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(manager,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));var eligibility=new ProjectSubjectEligibilityPort(){public boolean canView(SubjectRef s,ProjectRef p){return !s.equals(denied);}public boolean canPerform(SubjectRef s,ProjectRef p,ProjectAction a){return !s.equals(denied);}};var service=new TestManagementService(ds,access,(a,p,id,v)->{},eligibility);var caseId=UUID.randomUUID();service.create(actor,project,caseId,"测试","步骤","预期",null,null);var request=UUID.randomUUID();
        assertThrows(IllegalArgumentException.class,()->service.assignBatch(actor,project,caseId,request,1,java.util.List.of(one,denied),null));assertTrue(service.assignments(actor,project,caseId).isEmpty());
        var result=service.assignBatch(actor,project,caseId,request,1,java.util.List.of(one,two),null);assertEquals(2,result.size());assertEquals(result,service.assignBatch(actor,project,caseId,request,1,java.util.List.of(one,two),null));assertEquals(2,service.assignments(actor,project,caseId).size());
        assertThrows(TestManagementConflictException.class,()->service.assignBatch(actor,project,caseId,request,1,java.util.List.of(two,one),null));assertThrows(IllegalArgumentException.class,()->service.assignBatch(actor,project,caseId,UUID.randomUUID(),1,java.util.List.of(one,one),null));
        var concurrent=UUID.randomUUID();var gate=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);try{var first=pool.submit(()->{gate.await();return service.assignBatch(actor,project,caseId,concurrent,1,java.util.List.of(one,two),null);});var second=pool.submit(()->{gate.await();return service.assignBatch(actor,project,caseId,concurrent,1,java.util.List.of(one,two),null);});gate.countDown();assertEquals(first.get(),second.get());assertEquals(4,service.assignments(actor,project,caseId).size());}catch(Exception failure){throw new AssertionError(failure);}finally{pool.shutdownNow();}
        access.revoke(manager,project);assertThrows(ProjectAccessDeniedException.class,()->service.assignBatch(actor,project,caseId,request,1,java.util.List.of(one,two),null));
    }
    @Test void executionDefectUnlinkIsAuditedIdempotentAndCanBeRelinked() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);
        var subject=new SubjectRef("issuer","unlink-tester",true);var tenant=new TenantId("unlink-test");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(subject,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));
        var tests=new TestManagementService(ds,access,(a,p,id,v)->{});var caseId=UUID.randomUUID();var run=UUID.randomUUID();tests.create(actor,project,caseId,"测试","步骤","预期",null,null);tests.execute(actor,project,caseId,run,1,"FAIL","问题");
        var links=new TestExecutionDefectLinks(ds,access,(a,p,id)->{});var defect=UUID.randomUUID();var link=UUID.randomUUID();links.link(actor,project,caseId,run,link,defect);
        var removal=UUID.randomUUID();var revoked=links.unlink(actor,project,caseId,run,link,removal,"误关联");assertEquals(revoked,links.unlink(actor,project,caseId,run,link,removal,"误关联"));assertEquals("误关联",revoked.reason());assertTrue(links.page(actor,project,caseId,run,null,50).items().isEmpty());
        assertThrows(TestManagementConflictException.class,()->links.link(actor,project,caseId,run,link,defect));
        assertThrows(TestManagementConflictException.class,()->links.unlink(actor,project,caseId,run,link,removal,"其他原因"));assertThrows(TestManagementConflictException.class,()->links.unlink(actor,project,caseId,run,link,UUID.randomUUID(),"误关联"));
        assertTrue(links.byDefect(actor,project,defect,null,50).items().isEmpty());
        links.link(actor,project,caseId,run,UUID.randomUUID(),defect);assertEquals(1,links.page(actor,project,caseId,run,null,50).items().size());assertEquals(2,links.history(actor,project,caseId,run,null,50).items().size());
        var references=links.byDefect(actor,project,defect,null,50);assertEquals(1,references.items().size());assertEquals(caseId,references.items().getFirst().caseId());assertEquals("测试",references.items().getFirst().caseTitle());assertEquals("FAIL",references.items().getFirst().result());
        access.revoke(subject,project);assertThrows(ProjectAccessDeniedException.class,()->links.unlink(actor,project,caseId,run,link,removal,"误关联"));
    }
    @Test void executionDefectLinksCheckScopePermissionsAndIdempotency() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);
        var subject=new SubjectRef("issuer","link-tester",true);var tenant=new TenantId("link-test");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(subject,tenant,"r");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS));
        var tests=new TestManagementService(ds,access,(a,p,id,v)->{});var caseId=UUID.randomUUID();var executionId=UUID.randomUUID();tests.create(actor,project,caseId,"登录","步骤","结果",null,null);tests.execute(actor,project,caseId,executionId,1,"FAIL","登录失败");
        var defect=UUID.randomUUID();var links=new TestExecutionDefectLinks(ds,access,(a,p,id)->{if(!p.equals(project) || !id.equals(defect))throw new IllegalArgumentException("not a visible defect");});var request=UUID.randomUUID();
        var linked=links.link(actor,project,caseId,executionId,request,defect);assertEquals(linked,links.link(actor,project,caseId,executionId,request,defect));assertEquals(1,links.page(actor,project,caseId,executionId,null,50).items().size());
        assertThrows(IllegalArgumentException.class,()->links.link(actor,project,caseId,executionId,UUID.randomUUID(),UUID.randomUUID()));
        assertThrows(TestManagementConflictException.class,()->links.link(actor,project,caseId,executionId,request,UUID.randomUUID()));
        assertThrows(RuntimeException.class,()->links.page(actor,project,caseId,UUID.randomUUID(),null,50));
        var other=new ProjectRef(tenant,"other");access.grant(subject,other,Set.of(ProjectAction.VIEW,ProjectAction.EXECUTE_TESTS));assertThrows(RuntimeException.class,()->links.page(actor,other,caseId,executionId,null,50));
        access.revoke(subject,project);assertThrows(ProjectAccessDeniedException.class,()->links.page(actor,project,caseId,executionId,null,50));
    }
    @Test void batchDispatchIsAtomicAndIdempotent() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        TestManagementSchemaMigrator.migrate(ds);
        var manager=new SubjectRef("issuer","batch-manager",true); var one=new SubjectRef("issuer","batch-one",true); var two=new SubjectRef("issuer","batch-two",true); var denied=new SubjectRef("issuer","denied",true);
        var tenant=new TenantId("batch-dispatch"); var project=new ProjectRef(tenant,"p"); var actor=new TrustedRequestContext(manager,tenant,"m");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard()); access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));
        var eligible=new ProjectSubjectEligibilityPort(){ public boolean canView(SubjectRef s, ProjectRef p){return !s.equals(denied);} public boolean canPerform(SubjectRef s,ProjectRef p,ProjectAction a){return !s.equals(denied);} };
        var service=new TestManagementService(ds,access,(a,p,id,v)->{},eligible);
        var caseId=UUID.randomUUID(); service.create(actor,project,caseId,"测试","步骤","结果",null,null);
        var plan=UUID.randomUUID(); service.createPlan(actor,project,plan,"多人计划"); service.addPlanCase(actor,project,plan,caseId,1,1);
        var request=UUID.randomUUID();
        assertThrows(IllegalArgumentException.class,()->service.dispatchPlanBatch(actor,project,plan,request,2,java.util.List.of(one,denied),null));
        assertEquals("DRAFT",service.plan(actor,project,plan).status());
        assertTrue(service.planAssignmentsPage(actor,project,plan,null,100).items().isEmpty());
        var result=service.dispatchPlanBatch(actor,project,plan,request,2,java.util.List.of(one,two),null);
        assertEquals(4,result.version()); assertEquals("ACTIVE",result.status());
        assertEquals(result,service.dispatchPlanBatch(actor,project,plan,request,2,java.util.List.of(one,two),null));
        assertEquals(2,service.planAssignmentsPage(actor,project,plan,null,100).items().size());
        access.grant(one,project,Set.of(ProjectAction.VIEW,ProjectAction.EXECUTE_TESTS));var assignment=service.planAssignmentsPage(actor,project,plan,null,100).items().stream().filter(item->item.assigneeSubject().equals(one.subject())).findFirst().orElseThrow();var execution=UUID.randomUUID();service.executeAssignment(new TrustedRequestContext(one,tenant,"one"),project,assignment.id(),execution,"PASS","");assertEquals(1L,service.executionCounts(actor,project,null,null,plan).get("PASS"));assertEquals(execution,service.projectExecutions(actor,project,"ALL",null,10,null,null,plan).items().getFirst().id());
        assertThrows(TestManagementConflictException.class,()->service.dispatchPlanBatch(actor,project,plan,request,2,java.util.List.of(two,one),null));
        access.revoke(manager,project);
        assertThrows(ProjectAccessDeniedException.class,()->service.dispatchPlanBatch(actor,project,plan,request,2,java.util.List.of(one,two),null));
    }
    @Test void versionsCasesAndRecordsActualExecutionsWithoutCrossProjectAccess() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        TestManagementSchemaMigrator.migrate(ds);
        var subject = new SubjectRef("issuer", "tester", true);
        var tenant = new TenantId("a"); var project = new ProjectRef(tenant, "p");
        var context = new TrustedRequestContext(subject, tenant, "request");
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(subject, project, Set.of(ProjectAction.VIEW, ProjectAction.MANAGE_TEST_CASES, ProjectAction.EXECUTE_TESTS));
        var service = new TestManagementService(ds, access, (actor, target, id, version) -> {});
        var caseId = UUID.randomUUID();
        var first = service.create(context, project, caseId, "登录校验", "输入正确凭据", "登录成功", null, null);
        assertEquals(1, first.version());
        assertTrue(service.executions(context, project, caseId).isEmpty());
        var second = service.revise(context, project, caseId, 1, "登录校验", "输入错误凭据", "提示错误", null, null);
        assertEquals(2, second.version());
        assertEquals(second, service.current(context, project, caseId));
        assertThrows(RuntimeException.class, () -> service.revise(context, project, caseId, 1, "冲突", "步骤", "预期", null, null));
        var runId = UUID.randomUUID();
        var execution = service.execute(context, project, caseId, runId, 1, "PASS", "实际登录成功");
        assertEquals(execution, service.execute(context, project, caseId, runId, 1, "PASS", "实际登录成功"));
        assertEquals(1, execution.caseVersion());
        assertEquals("tester", execution.actorSubject());
        assertNotNull(execution.executedAt());
        assertThrows(RuntimeException.class, () -> service.execute(context, project, caseId, runId, 1, "FAIL", "不同结果"));
        assertThrows(IllegalArgumentException.class, () -> service.execute(context, project, caseId, UUID.randomUUID(), 2, "FAIL", ""));
        assertEquals(1, service.executions(context, project, caseId).size());
        assertThrows(ProjectAccessDeniedException.class, () -> service.list(context, new ProjectRef(tenant, "other")));
        access.revoke(subject, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.executions(context, project, caseId));
        assertThrows(ProjectAccessDeniedException.class, () -> service.current(context, project, caseId));
    }

    @Test void requiresSeparatePermissionsAndRejectsUnavailableRequirementVersion() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        TestManagementSchemaMigrator.migrate(ds);
        var user = new SubjectRef("issuer", "reader", true); var tenant = new TenantId("test-auth"); var project = new ProjectRef(tenant, "p");
        var actor = new TrustedRequestContext(user, tenant, "request"); var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(user, project, Set.of(ProjectAction.VIEW));
        var service = new TestManagementService(ds, access, (ctx, target, id, version) -> { throw new IllegalArgumentException("requirement unavailable"); });
        var id = UUID.randomUUID();
        assertThrows(ProjectAccessDeniedException.class, () -> service.create(actor, project, id, "用例", "步骤", "预期", null, null));
        access.grant(user, project, Set.of(ProjectAction.VIEW, ProjectAction.MANAGE_TEST_CASES));
        assertThrows(IllegalArgumentException.class, () -> service.create(actor, project, id, "用例", "步骤", "预期", UUID.randomUUID(), 1L));
        assertTrue(service.list(actor, project).isEmpty());
        service.create(actor, project, id, "用例", "步骤", "预期", null, null);
        assertThrows(ProjectAccessDeniedException.class, () -> service.execute(actor, project, id, UUID.randomUUID(), 1, "PASS", ""));
        access.grant(user, project, Set.of(ProjectAction.VIEW, ProjectAction.EXECUTE_TESTS));
        assertThrows(IllegalArgumentException.class, () -> service.execute(actor, project, id, UUID.randomUUID(), 1, null, ""));
        assertTrue(service.executions(actor, project, id).isEmpty());
    }


    @Test void assignmentPinsVersionAndCompletesOnlyWithTheAssigneesExecution() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        TestManagementSchemaMigrator.migrate(ds);
        var manager = new SubjectRef("issuer", "manager", true); var tester = new SubjectRef("issuer", "tester2", true);
        var tenant = new TenantId("assignment"); var project = new ProjectRef(tenant, "p");
        var managerContext = new TrustedRequestContext(manager, tenant, "m"); var testerContext = new TrustedRequestContext(tester, tenant, "t");
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(manager, project, Set.of(ProjectAction.VIEW, ProjectAction.MANAGE_TEST_CASES));
        access.grant(tester, project, Set.of(ProjectAction.VIEW, ProjectAction.EXECUTE_TESTS));
        var eligibility = new ProjectSubjectEligibilityPort() { public boolean canView(SubjectRef s, ProjectRef p) { return s.equals(tester); } public boolean canPerform(SubjectRef s, ProjectRef p, ProjectAction a) { return s.equals(tester) && a == ProjectAction.EXECUTE_TESTS; } };
        var service = new TestManagementService(ds, access, (a,p,id,v) -> {}, eligibility);
        var id = UUID.randomUUID(); service.create(managerContext, project, id, "核验", "操作", "预期", null, null);
        var assignmentId = UUID.randomUUID();
        var assignment = service.assign(managerContext, project, id, assignmentId, 1, tester, java.time.LocalDate.parse("2026-11-25"));
        assertEquals(assignment, service.assign(managerContext, project, id, assignmentId, 1, tester, java.time.LocalDate.parse("2026-11-25")));
        assertEquals("PENDING", assignment.status());
        assertEquals(1, service.assignments(managerContext, project, id).size());
        assertThrows(ProjectAccessDeniedException.class, () -> service.assignments(testerContext, project, id));
        assertEquals(1, service.myAssignments(testerContext, project).size());
        assertEquals(assignment, service.myAssignment(testerContext, project, assignmentId));
        assertEquals(1, service.myAssignmentsPage(testerContext, project, null, 1).items().size());
        var moreId = UUID.randomUUID(); service.assign(managerContext, project, id, moreId, 1, tester, null);
        var firstPage = service.myAssignmentsPage(testerContext, project, null, 1);
        assertNotNull(firstPage.nextCursor());
        var nextPage = service.myAssignmentsPage(testerContext, project, firstPage.nextCursor(), 1);
        assertEquals(1, nextPage.items().size()); assertNull(nextPage.nextCursor());
        assertNotEquals(firstPage.items().getFirst().id(), nextPage.items().getFirst().id());
        service.executeAssignment(testerContext, project, moreId, UUID.randomUUID(), "PASS", "");
        service.revise(managerContext, project, id, 1, "新版本", "操作2", "预期2", null, null);
        var another = new SubjectRef("issuer", "other-tester", true);
        access.grant(another, project, Set.of(ProjectAction.VIEW, ProjectAction.EXECUTE_TESTS));
        assertThrows(ProjectAccessDeniedException.class, () -> service.executeAssignment(new TrustedRequestContext(another, tenant, "other"), project, assignmentId, UUID.randomUUID(), "PASS", ""));
        assertThrows(ProjectAccessDeniedException.class, () -> service.myAssignment(new TrustedRequestContext(another, tenant, "other"), project, assignmentId));
        var runId = UUID.randomUUID();
        var completed = service.executeAssignment(testerContext, project, assignmentId, runId, "FAIL", "结果不符");
        assertEquals("COMPLETED", completed.status());
        assertEquals("COMPLETED", service.assignments(managerContext, project, id).stream().filter(a -> a.id().equals(assignmentId)).findFirst().orElseThrow().status());
        assertEquals("FAIL", service.assignments(managerContext, project, id).stream().filter(a -> a.id().equals(assignmentId)).findFirst().orElseThrow().outcome());
        assertEquals(1, completed.caseVersion());
        assertEquals(completed, service.executeAssignment(testerContext, project, assignmentId, runId, "FAIL", "结果不符"));
        assertThrows(RuntimeException.class, () -> service.executeAssignment(testerContext, project, assignmentId, UUID.randomUUID(), "PASS", ""));
        assertEquals(2, service.executions(testerContext, project, id).size());
        assertTrue(service.myAssignments(testerContext, project).isEmpty());
        var blockedId=UUID.randomUUID(); var blockedRun=UUID.randomUUID();
        service.assign(managerContext, project, id, blockedId, 2, tester, null);
        var blocked=service.executeAssignment(testerContext, project, blockedId, blockedRun, "BLOCKED", "环境不可用");
        assertEquals("PENDING", blocked.status());
        assertEquals("BLOCKED", blocked.outcome());
        assertEquals(blockedRun, blocked.executionId());
        assertEquals("环境不可用",service.myAssignmentsPage(testerContext,project,null,100).items().stream().filter(row->row.id().equals(blockedId)).findFirst().orElseThrow().blockReason());
        assertEquals(blocked, service.executeAssignment(testerContext, project, blockedId, blockedRun, "BLOCKED", "环境不可用"));
        assertEquals(1, service.myAssignments(testerContext, project).size());
        var secondBlockedRun = UUID.randomUUID();
        service.executeAssignment(testerContext, project, blockedId, secondBlockedRun, "BLOCKED", "依赖未就绪");
        assertEquals("依赖未就绪",service.myAssignmentsPage(testerContext,project,null,100).items().stream().filter(row->row.id().equals(blockedId)).findFirst().orElseThrow().blockReason());
        var longNote="环境不可用".repeat(110);var longRun=UUID.randomUUID();service.executeAssignment(testerContext,project,blockedId,longRun,"BLOCKED",longNote);var summaryReason=service.myAssignmentsPage(testerContext,project,null,100).items().stream().filter(row->row.id().equals(blockedId)).findFirst().orElseThrow().blockReason();assertTrue(summaryReason.endsWith("…（完整说明请查看执行详情）"));assertEquals(longNote,service.getExecution(testerContext,project,id,longRun).notes());
        assertEquals(longRun, service.executeAssignment(testerContext, project, blockedId, blockedRun, "BLOCKED", "环境不可用").executionId());
        assertEquals("COMPLETED", service.executeAssignment(testerContext, project, blockedId, UUID.randomUUID(), "PASS", "实际通过").status());
        assertEquals("COMPLETED", service.executeAssignment(testerContext, project, blockedId, blockedRun, "BLOCKED", "环境不可用").status());
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(ds);
        assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM test_assignment_execution_links WHERE assignment_id=?", Integer.class, blockedId.toString()));
        var standalone = UUID.randomUUID(); service.execute(testerContext, project, id, standalone, 2, "PASS", "原有执行");
        var anotherAssignment=UUID.randomUUID(); service.assign(managerContext, project, id, anotherAssignment, 2, tester, null);
        assertThrows(TestManagementConflictException.class, () -> service.executeAssignment(testerContext, project, anotherAssignment, standalone, "PASS", "原有执行"));
        assertThrows(IllegalArgumentException.class, () -> service.assign(managerContext, project, id, UUID.randomUUID(), 1, new SubjectRef("issuer", "not-tester", true), null));
        access.revoke(tester, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.myAssignments(testerContext, project));
        assertThrows(ProjectAccessDeniedException.class, () -> service.myAssignmentsPage(testerContext, project,null,100));
    }

    @Test void pagesCasesWithoutDuplicatesAndEnforcesProjectAccess() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        TestManagementSchemaMigrator.migrate(ds);
        var subject = new SubjectRef("issuer", "pager", true); var tenant = new TenantId("paging"); var project = new ProjectRef(tenant, "p");
        var actor = new TrustedRequestContext(subject, tenant, "request"); var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(subject, project, Set.of(ProjectAction.VIEW, ProjectAction.MANAGE_TEST_CASES));
        var service = new TestManagementService(ds, access, (a,p,id,v) -> {});
        long namespace=UUID.randomUUID().getMostSignificantBits();
        for (int i=1; i<=5; i++) service.create(actor, project, new UUID(namespace,i), "用例"+i, "步骤", "预期", null, null);
        var page1 = service.page(actor, project, null, 2); var page2 = service.page(actor, project, page1.nextCursor(), 2); var page3 = service.page(actor, project, page2.nextCursor(), 2);
        assertEquals(2, page1.items().size()); assertEquals(2, page2.items().size()); assertEquals(1, page3.items().size()); assertNull(page3.nextCursor());
        assertEquals(5, java.util.stream.Stream.of(page1, page2, page3).flatMap(p -> p.items().stream()).map(c -> c.id()).distinct().count());
        assertThrows(IllegalArgumentException.class, () -> service.page(actor, project, null, 0));
        access.revoke(subject, project); assertThrows(ProjectAccessDeniedException.class, () -> service.page(actor, project, page1.nextCursor(), 2));
    }
    @Test void historyPagesRemainStableForEqualTimestampsAndRecheckPermissions() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()); TestManagementSchemaMigrator.migrate(ds);
        var user = new SubjectRef("issuer", "history", true); var tenant = new TenantId("history"); var project = new ProjectRef(tenant, "p");
        var actor = new TrustedRequestContext(user, tenant, "request"); var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(user, project, Set.of(ProjectAction.VIEW, ProjectAction.MANAGE_TEST_CASES, ProjectAction.EXECUTE_TESTS));
        var eligibility = new ProjectSubjectEligibilityPort() { public boolean canView(SubjectRef s, ProjectRef p) { return true; } public boolean canPerform(SubjectRef s, ProjectRef p, ProjectAction a) { return true; } };
        var service = new TestManagementService(ds, access, (a,p,id,v) -> {}, eligibility);
        var id = UUID.randomUUID(); service.create(actor, project, id, "用例", "步骤", "预期", null, null);
        for (int n=0; n<5; n++) { service.execute(actor, project, id, UUID.randomUUID(), 1, "PASS", ""); service.assign(actor, project, id, UUID.randomUUID(), 1, user, null); }
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(ds);
        jdbc.update("UPDATE test_executions SET executed_at='2026-11-20 00:00:00.123456' WHERE case_id=?", id.toString());
        jdbc.update("UPDATE test_assignments SET created_at='2026-11-20 00:00:00.123456' WHERE case_id=?", id.toString());
        var e1=service.executionPage(actor,project,id,null,2); var e2=service.executionPage(actor,project,id,e1.nextCursor(),2); var e3=service.executionPage(actor,project,id,e2.nextCursor(),2);
        assertEquals(5, java.util.stream.Stream.of(e1,e2,e3).flatMap(p -> p.items().stream()).map(e -> e.id()).distinct().count()); assertNull(e3.nextCursor());
        var a1=service.assignmentPage(actor,project,id,null,2); var a2=service.assignmentPage(actor,project,id,a1.nextCursor(),2); var a3=service.assignmentPage(actor,project,id,a2.nextCursor(),2);
        assertEquals(5, java.util.stream.Stream.of(a1,a2,a3).flatMap(p -> p.items().stream()).map(a -> a.id()).distinct().count()); assertNull(a3.nextCursor());
        assertThrows(IllegalArgumentException.class, () -> service.executionPage(actor,project,id,"invalid",2));
        access.revoke(user, project); assertThrows(ProjectAccessDeniedException.class, () -> service.assignmentPage(actor,project,id,a1.nextCursor(),2));
    }
    @Test void managersCanCancelOrReassignPendingTestsWithAuditedIdempotence() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()); TestManagementSchemaMigrator.migrate(ds);
        var manager=new SubjectRef("issuer","handover-manager",true); var tester=new SubjectRef("issuer","handover-tester",true); var replacement=new SubjectRef("issuer","replacement",true);
        var tenant=new TenantId("handover"); var project=new ProjectRef(tenant,"p"); var actor=new TrustedRequestContext(manager,tenant,"m"); var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES)); access.grant(tester,project,Set.of(ProjectAction.VIEW,ProjectAction.EXECUTE_TESTS)); access.grant(replacement,project,Set.of(ProjectAction.VIEW,ProjectAction.EXECUTE_TESTS));
        var eligibility=new ProjectSubjectEligibilityPort() { public boolean canView(SubjectRef s,ProjectRef p) { return true; } public boolean canPerform(SubjectRef s,ProjectRef p,ProjectAction a) { return s.equals(tester) || s.equals(replacement); } };
        var service=new TestManagementService(ds,access,(a,p,id,v)->{},eligibility); var caseId=UUID.randomUUID(); service.create(actor,project,caseId,"登录","操作","通过",null,null);
        var old=UUID.randomUUID(); service.assign(actor,project,caseId,old,1,tester,null); var request=UUID.randomUUID(); var next=UUID.randomUUID();
        var transferred=service.reassign(actor,project,old,request,next,replacement,"人员调整");
        assertEquals(next,transferred.id()); assertEquals("PENDING",transferred.status()); assertEquals(1,transferred.caseVersion());
        assertEquals(transferred,service.reassign(actor,project,old,request,next,replacement,"人员调整"));
        assertThrows(TestManagementConflictException.class,()->service.reassign(actor,project,old,request,next,replacement,"不同原因"));
        assertTrue(service.myAssignments(new TrustedRequestContext(tester,tenant,"t"),project).isEmpty());
        assertEquals("CANCELLED",service.assignments(actor,project,caseId).stream().filter(a->a.id().equals(old)).findFirst().orElseThrow().status());
        var cancelId=UUID.randomUUID(); assertEquals("CANCELLED",service.cancelAssignment(actor,project,next,cancelId,"计划调整").status());
        assertEquals("CANCELLED",service.cancelAssignment(actor,project,next,cancelId,"计划调整").status());
        assertThrows(TestManagementConflictException.class,()->service.cancelAssignment(actor,project,next,UUID.randomUUID(),"再次取消"));
        assertThrows(TestManagementConflictException.class,()->service.executeAssignment(new TrustedRequestContext(replacement,tenant,"r"),project,next,UUID.randomUUID(),"PASS",""));
        var history=service.assignmentTransitions(actor,project,caseId,old); assertEquals(1,history.size()); assertEquals("人员调整",history.getFirst().reason()); assertEquals(next,history.getFirst().newAssignmentId());
        var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds); assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM test_assignment_transitions WHERE assignment_id IN (?,?)",Integer.class,old.toString(),next.toString()));
        var contested=UUID.randomUUID(); service.assign(actor,project,caseId,contested,1,tester,null);
        var gate=new java.util.concurrent.CountDownLatch(1); var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> cancel=() -> { gate.await(); try { service.cancelAssignment(actor,project,contested,UUID.randomUUID(),"并发取消"); return true; } catch (TestManagementConflictException expected) { return false; } };
            java.util.concurrent.Callable<Boolean> reassign=() -> { gate.await(); try { service.reassign(actor,project,contested,UUID.randomUUID(),UUID.randomUUID(),replacement,"并发交接"); return true; } catch (TestManagementConflictException expected) { return false; } };
            var a=pool.submit(cancel); var b=pool.submit(reassign); gate.countDown(); assertNotEquals(a.get(),b.get());
            assertEquals(1,service.assignmentTransitions(actor,project,caseId,contested).size());
        } catch (Exception failure) { throw new AssertionError(failure); } finally { pool.shutdownNow(); }
        var executing=UUID.randomUUID(); service.assign(actor,project,caseId,executing,1,tester,null);
        var gate2=new java.util.concurrent.CountDownLatch(1); var pool2=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> cancel=() -> { gate2.await(); try { service.cancelAssignment(actor,project,executing,UUID.randomUUID(),"计划调整"); return true; } catch (TestManagementConflictException expected) { return false; } };
            java.util.concurrent.Callable<Boolean> run=() -> { gate2.await(); try { service.executeAssignment(new TrustedRequestContext(tester,tenant,"t"),project,executing,UUID.randomUUID(),"PASS",""); return true; } catch (TestManagementConflictException expected) { return false; } };
            var a=pool2.submit(cancel); var b=pool2.submit(run); gate2.countDown(); assertNotEquals(a.get(),b.get());
            var recorded=jdbc.queryForObject("SELECT COUNT(*) FROM test_assignment_execution_links WHERE assignment_id=?",Integer.class,executing.toString());
            assertEquals(b.get() ? 1 : 0,recorded);
        } catch (Exception failure) { throw new AssertionError(failure); } finally { pool2.shutdownNow(); }
    }
    @Test void testPlanPinsCaseVersionsAndDispatchesAtomicallyToPersonalWork() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()); TestManagementSchemaMigrator.migrate(ds);
        var manager=new SubjectRef("issuer","plan-manager",true); var tester=new SubjectRef("issuer","plan-tester",true);
        var tenant=new TenantId("plans"); var project=new ProjectRef(tenant,"p"); var actor=new TrustedRequestContext(manager,tenant,"m"); var testerContext=new TrustedRequestContext(tester,tenant,"t");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard()); access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES)); access.grant(tester,project,Set.of(ProjectAction.VIEW,ProjectAction.EXECUTE_TESTS));
        var eligibility=new ProjectSubjectEligibilityPort() { public boolean canView(SubjectRef s,ProjectRef p) { return s.equals(tester) || (s.subject().equals("plan-replacement") || s.subject().equals("plan-second")); } public boolean canPerform(SubjectRef s,ProjectRef p,ProjectAction a) { return s.equals(tester) || (s.subject().equals("plan-replacement") || s.subject().equals("plan-second")); } };
        var service=new TestManagementService(ds,access,(a,p,id,v)->{},eligibility);
        var c1=UUID.randomUUID(); var c2=UUID.randomUUID(); service.create(actor,project,c1,"用例一","步骤","预期",null,null); service.create(actor,project,c2,"用例二","步骤","预期",null,null);
        var id=UUID.randomUUID(); var plan=service.createPlan(actor,project,id,"回归测试"); assertEquals("DRAFT",plan.status()); assertEquals(plan,service.createPlan(actor,project,id,"回归测试"));
        assertThrows(IllegalArgumentException.class,()->service.dispatchPlan(actor,project,id,UUID.randomUUID(),1,tester,null));
        assertEquals(2,service.addPlanCase(actor,project,id,c1,1,1).version());
        assertThrows(TestManagementConflictException.class,()->service.addPlanCase(actor,project,id,c2,1,1));
        assertEquals(3,service.addPlanCase(actor,project,id,c2,1,2).version()); assertEquals(4,service.removePlanCase(actor,project,id,c2,3).version()); assertEquals(5,service.addPlanCase(actor,project,id,c2,1,4).version()); service.revise(actor,project,c1,1,"新版","新步骤","新预期",null,null);
        assertThrows(TestManagementConflictException.class,()->service.dispatchPlan(actor,project,id,UUID.randomUUID(),4,tester,null));
        assertTrue(service.myAssignments(testerContext,project).isEmpty());
        var request=UUID.randomUUID(); var dispatched=service.dispatchPlan(actor,project,id,request,5,tester,java.time.LocalDate.parse("2026-11-25"));
        assertEquals("ACTIVE",dispatched.status()); assertEquals(dispatched,service.dispatchPlan(actor,project,id,request,5,tester,java.time.LocalDate.parse("2026-11-25")));
        var summary=service.planExecutionSummary(actor,project,id); assertEquals(2,summary.pending()); assertEquals(0,summary.passed()); assertEquals(0,summary.cancelled()); assertEquals(2,service.planExecutionSummary(testerContext,project,id).pending());
        assertEquals(2,service.myAssignments(testerContext,project).size()); assertTrue(service.myAssignments(testerContext,project).stream().allMatch(a->a.caseVersion()==1));
        assertTrue(service.myAssignmentsPage(testerContext,project,null,100).items().stream().allMatch(a->id.equals(a.planId()) && "回归测试".equals(a.planTitle())));
        assertEquals(2,service.planAssignments(actor,project,id).size());
        assertEquals(2,service.planAssignments(testerContext,project,id).size());
        var original=service.myAssignments(testerContext,project).getFirst();
        var detail=service.myAssignment(testerContext,project,original.id()); assertEquals(id,detail.planId()); assertEquals("回归测试",detail.planTitle());
        var replacement=new SubjectRef("issuer","plan-replacement",true); access.grant(replacement,project,Set.of(ProjectAction.VIEW,ProjectAction.EXECUTE_TESTS));
        var newId=UUID.randomUUID(); service.reassign(actor,project,original.id(),UUID.randomUUID(),newId,replacement,"人员变动");
        var updatedSummary=service.planExecutionSummary(actor,project,id); assertEquals(2,updatedSummary.pending()); assertEquals(1,updatedSummary.cancelled());
        var reassigned=service.myAssignmentsPage(new TrustedRequestContext(replacement,tenant,"r"),project,null,100).items().getFirst(); assertEquals(newId,reassigned.id()); assertEquals(id,reassigned.planId()); assertEquals("回归测试",reassigned.planTitle());
        assertEquals(3,service.planAssignments(actor,project,id).size()); assertTrue(service.planAssignments(actor,project,id).stream().anyMatch(a->a.id().equals(newId)));
        assertThrows(TestManagementConflictException.class,()->service.dispatchPlan(actor,project,id,UUID.randomUUID(),6,replacement,null));
        var second=new SubjectRef("issuer","plan-second",true); access.grant(second,project,Set.of(ProjectAction.VIEW,ProjectAction.EXECUTE_TESTS));
        var secondRequest=UUID.randomUUID(); var extended=service.dispatchPlan(actor,project,id,secondRequest,6,second,null); assertEquals(7,extended.version());
        assertEquals(2,service.myAssignments(new TrustedRequestContext(second,tenant,"s"),project).size()); assertEquals(5,service.planAssignments(actor,project,id).size());
        assertEquals(extended,service.dispatchPlan(actor,project,id,secondRequest,6,second,null));
        assertThrows(TestManagementConflictException.class,()->service.reassign(actor,project,newId,UUID.randomUUID(),UUID.randomUUID(),second,"避免重复"));
        var replacementContext=new TrustedRequestContext(replacement,tenant,"replacement"); service.executeAssignment(replacementContext,project,newId,UUID.randomUUID(),"BLOCKED","等待环境"); assertEquals(1,service.planExecutionSummary(actor,project,id).blocked()); service.executeAssignment(replacementContext,project,newId,UUID.randomUUID(),"PASS",""); var completeSummary=service.planExecutionSummary(actor,project,id); assertEquals(1,completeSummary.passed()); assertEquals(0,completeSummary.blocked()); assertEquals(0,completeSummary.unknown());
        var secondContext=new TrustedRequestContext(second,tenant,"second"); var secondTasks=service.myAssignments(secondContext,project); service.executeAssignment(secondContext,project,secondTasks.get(0).id(),UUID.randomUUID(),"FAIL","未通过"); service.executeAssignment(secondContext,project,secondTasks.get(1).id(),UUID.randomUUID(),"SKIPPED","暂不执行"); var outcomes=service.planExecutionSummary(actor,project,id); assertEquals(1,outcomes.failed()); assertEquals(1,outcomes.skipped()); assertEquals(1,outcomes.cancelled());
        assertThrows(TestManagementConflictException.class,()->service.dispatchPlan(actor,project,id,UUID.randomUUID(),7,second,null));
        var closeRequest=UUID.randomUUID(); assertThrows(TestManagementConflictException.class,()->service.completePlan(actor,project,id,closeRequest,7));
        for(var a:service.planAssignments(actor,project,id)) if(a.status().equals("PENDING")) service.cancelAssignment(actor,project,a.id(),UUID.randomUUID(),"计划收尾");
        var closed=service.completePlan(actor,project,id,closeRequest,7); assertEquals("CLOSED",closed.status()); assertEquals(8,closed.version());
        assertEquals(closed,service.completePlan(actor,project,id,closeRequest,7));
        assertEquals("plan-manager",service.planClosure(actor,project,id).getFirst().actorSubject());
        assertThrows(TestManagementConflictException.class,()->service.dispatchPlan(actor,project,id,UUID.randomUUID(),8,tester,null));
        assertThrows(TestManagementConflictException.class,()->service.completePlan(actor,project,id,UUID.randomUUID(),8));



        assertThrows(TestManagementConflictException.class,()->service.addPlanCase(actor,project,id,c1,2,5));
        assertThrows(TestManagementConflictException.class,()->service.dispatchPlan(actor,project,id,request,5,tester,null));
        assertThrows(ProjectAccessDeniedException.class,()->service.listPlans(actor,new ProjectRef(tenant,"other")));
        var retryPlan=UUID.randomUUID(); service.createPlan(actor,project,retryPlan,"回滚测试"); service.addPlanCase(actor,project,retryPlan,c1,1,1); service.addPlanCase(actor,project,retryPlan,c2,1,2);
        var collisionRequest=UUID.randomUUID(); var collisionCase=c1.toString().compareTo(c2.toString())>0 ? c1 : c2;
        var collisionId=UUID.nameUUIDFromBytes(("test-plan:"+collisionRequest+":"+collisionCase).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        service.assign(actor,project,collisionCase,collisionId,1,tester,null);
        assertThrows(TestManagementConflictException.class,()->service.dispatchPlan(actor,project,retryPlan,collisionRequest,3,tester,null));
        assertEquals("DRAFT",service.plan(actor,project,retryPlan).status()); assertTrue(service.planAssignments(actor,project,retryPlan).isEmpty());
        var racePlan=UUID.randomUUID(); service.createPlan(actor,project,racePlan,"并发测试"); service.addPlanCase(actor,project,racePlan,c1,1,1); service.dispatchPlan(actor,project,racePlan,UUID.randomUUID(),2,tester,null);
        var originalRace=service.planAssignments(actor,project,racePlan).getFirst(); var gate=new java.util.concurrent.CountDownLatch(1); var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> dispatch=()->{gate.await(); try { service.dispatchPlan(actor,project,racePlan,UUID.randomUUID(),3,second,null); return true; } catch(RuntimeException conflict) { return false; }};
            java.util.concurrent.Callable<Boolean> handover=()->{gate.await(); try { service.reassign(actor,project,originalRace.id(),UUID.randomUUID(),UUID.randomUUID(),second,"并发交接"); return true; } catch(RuntimeException conflict) { return false; }};
            var a=pool.submit(dispatch);var b=pool.submit(handover);gate.countDown();assertNotEquals(a.get(),b.get());
            assertEquals(1,service.planAssignments(actor,project,racePlan).stream().filter(x->x.assigneeSubject().equals("plan-second") && x.status().equals("PENDING")).count());
        } catch(Exception failure) { throw new AssertionError(failure); } finally {pool.shutdownNow();}


    }
    @Test void preventsDuplicatePendingReviewsAcrossEntryPoints() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);
        var tenant=new TenantId("review-unique");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("issuer","manager",true);var one=new SubjectRef("issuer","one",true);var two=new SubjectRef("issuer","two",true);var actor=new TrustedRequestContext(manager,tenant,"r");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));access.grant(one,project,Set.of(ProjectAction.VIEW));
        var service=new TestManagementService(ds,access,(a,p,id,v)->{},(s,p)->true);var caseId=UUID.randomUUID();service.create(actor,project,caseId,"用例","步骤","结果",null,null);
        var first=UUID.randomUUID();service.requestReview(actor,project,caseId,first,1,one);assertEquals(first,service.requestReview(actor,project,caseId,first,1,one).id());
        assertThrows(TestManagementConflictException.class,()->service.requestReview(actor,project,caseId,UUID.randomUUID(),1,one));
        assertThrows(TestManagementConflictException.class,()->service.requestReviewBatch(actor,project,caseId,UUID.randomUUID(),1,List.of(one,two)));assertEquals(1,service.reviewHistory(actor,project,caseId,null,10).items().size());
        var second=UUID.randomUUID();service.requestReview(actor,project,caseId,second,1,two);
        assertThrows(TestManagementConflictException.class,()->service.reassignReview(actor,project,second,UUID.randomUUID(),UUID.randomUUID(),one,"调整"));
        assertEquals("PENDING",service.reviewHistory(actor,project,caseId,null,10).items().stream().filter(r->r.id().equals(second)).findFirst().orElseThrow().status());
        service.submitReview(new TrustedRequestContext(one,tenant,"r"),project,first,UUID.randomUUID(),"APPROVED","");
        assertEquals("PENDING",service.requestReview(actor,project,caseId,UUID.randomUUID(),1,one).status());
        service.revise(actor,project,caseId,1,"新版","步骤","结果",null,null);assertEquals("PENDING",service.requestReview(actor,project,caseId,UUID.randomUUID(),2,one).status());
    }
    @Test void concurrentSingleAndBatchReviewDoNotDuplicatePendingWork() throws Exception {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);
        var tenant=new TenantId("review-race");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("issuer","manager",true);var one=new SubjectRef("issuer","one",true);var two=new SubjectRef("issuer","two",true);var actor=new TrustedRequestContext(manager,tenant,"r");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));
        var service=new TestManagementService(ds,access,(a,p,id,v)->{},(s,p)->true);var caseId=UUID.randomUUID();service.create(actor,project,caseId,"用例","步骤","结果",null,null);
        var gate=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> single=()->{gate.await();try{service.requestReview(actor,project,caseId,UUID.randomUUID(),1,one);return true;}catch(TestManagementConflictException expected){return false;}};
            java.util.concurrent.Callable<Boolean> batch=()->{gate.await();try{service.requestReviewBatch(actor,project,caseId,UUID.randomUUID(),1,List.of(one,two));return true;}catch(TestManagementConflictException expected){return false;}};
            var a=pool.submit(single);var b=pool.submit(batch);gate.countDown();assertNotEquals(a.get(),b.get());
            assertEquals(1,service.reviewHistory(actor,project,caseId,null,10).items().stream().filter(r->r.reviewerSubject().equals("one") && r.status().equals("PENDING")).count());
        } finally {pool.shutdownNow();}
    }
    @Test void requestsMultipleReviewsAtomicallyWithSafeRetry() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var tenant=new TenantId("review-batch");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("issuer","manager",true);var one=new SubjectRef("issuer","one",true);var two=new SubjectRef("issuer","two",true);var bad=new SubjectRef("issuer","bad",true);var actor=new TrustedRequestContext(manager,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));access.grant(one,project,Set.of(ProjectAction.VIEW));access.grant(two,project,Set.of(ProjectAction.VIEW));var service=new TestManagementService(ds,access,(a,p,id,v)->{},(s,p)->!s.equals(bad));var caseId=UUID.randomUUID();service.create(actor,project,caseId,"用例","步骤","结果",null,null);var request=UUID.randomUUID();assertThrows(IllegalArgumentException.class,()->service.requestReviewBatch(actor,project,caseId,UUID.randomUUID(),1,List.of(one,bad)));assertTrue(service.reviewHistory(actor,project,caseId,null,10).items().isEmpty());var result=service.requestReviewBatch(actor,project,caseId,request,1,List.of(one,two));assertEquals(2,result.size());assertEquals(result,service.requestReviewBatch(actor,project,caseId,request,1,List.of(one,two)));assertThrows(TestManagementConflictException.class,()->service.requestReviewBatch(actor,project,caseId,request,1,List.of(two,one)));assertEquals(1,service.myReviews(new TrustedRequestContext(one,tenant,"x"),project,null,10).items().size());assertEquals(1,service.myReviews(new TrustedRequestContext(two,tenant,"x"),project,null,10).items().size());access.revoke(manager,project);assertThrows(ProjectAccessDeniedException.class,()->service.requestReviewBatch(actor,project,caseId,request,1,List.of(one,two)));
    }
    @Test void reviewBatchRollsBackIfInsertionFailsMidway(){
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TestManagementSchemaMigrator.migrate(ds);var tenant=new TenantId("review-rollback");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("issuer","manager",true);var one=new SubjectRef("issuer","one",true);var two=new SubjectRef("issuer","two",true);var other=new SubjectRef("issuer","other",true);var actor=new TrustedRequestContext(manager,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));var service=new TestManagementService(ds,access,(a,p,id,v)->{},(s,p)->true);var caseId=UUID.randomUUID();service.create(actor,project,caseId,"用例","步骤","结果",null,null);var request=UUID.randomUUID();var collision=UUID.nameUUIDFromBytes(("test-review-batch:"+request+":1").getBytes(java.nio.charset.StandardCharsets.UTF_8));service.requestReview(actor,project,caseId,collision,1,other);assertThrows(TestManagementConflictException.class,()->service.requestReviewBatch(actor,project,caseId,request,1,List.of(one,two)));assertEquals(1,service.reviewHistory(actor,project,caseId,null,10).items().size());var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM test_case_batch_reviews WHERE request_id=?",Integer.class,request.toString()));
    }
    @Test void reviewersRecordAConclusionForThePinnedCaseVersionOnly() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()); TestManagementSchemaMigrator.migrate(ds);
        var manager=new SubjectRef("issuer","review-manager",true);var reviewer=new SubjectRef("issuer","reviewer",true);var other=new SubjectRef("issuer","other-reviewer",true);
        var tenant=new TenantId("review");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(manager,tenant,"m");var reviewActor=new TrustedRequestContext(reviewer,tenant,"r");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_TEST_CASES));access.grant(reviewer,project,Set.of(ProjectAction.VIEW));access.grant(other,project,Set.of(ProjectAction.VIEW));
        var service=new TestManagementService(ds,access,(a,p,id,v)->{},(s,p)->s.equals(reviewer) || s.equals(other));var caseId=UUID.randomUUID();service.create(actor,project,caseId,"登录","步骤","结果",null,null);
        var reviewId=UUID.randomUUID(); var review=service.requestReview(actor,project,caseId,reviewId,1,reviewer);assertEquals("PENDING",review.status());
        assertEquals(review,service.requestReview(actor,project,caseId,reviewId,1,reviewer));service.revise(actor,project,caseId,1,"新版","步骤2","结果2",null,null);
        assertEquals(1,service.myReviews(reviewActor,project,null,10).items().size());
        assertThrows(ProjectAccessDeniedException.class,()->service.submitReview(new TrustedRequestContext(other,tenant,"o"),project,reviewId,UUID.randomUUID(),"APPROVED",""));
        assertThrows(IllegalArgumentException.class,()->service.submitReview(reviewActor,project,reviewId,UUID.randomUUID(),"CHANGES_REQUESTED",""));
        var request=UUID.randomUUID();var decision=service.submitReview(reviewActor,project,reviewId,request,"CHANGES_REQUESTED","请补充异常步骤");
        assertEquals("COMPLETED",decision.status());assertEquals(1,decision.caseVersion());assertEquals(decision,service.submitReview(reviewActor,project,reviewId,request,"CHANGES_REQUESTED","请补充异常步骤"));assertEquals(decision,service.myReview(reviewActor,project,reviewId));assertThrows(ProjectAccessDeniedException.class,()->service.myReview(new TrustedRequestContext(other,tenant,"o"),project,reviewId));
        assertThrows(TestManagementConflictException.class,()->service.submitReview(reviewActor,project,reviewId,request,"APPROVED",""));assertTrue(service.myReviews(reviewActor,project,null,10).items().isEmpty());
        var pending=UUID.randomUUID();service.requestReview(actor,project,caseId,pending,2,reviewer);var handover=UUID.randomUUID();var next=UUID.randomUUID();
        var moved=service.reassignReview(actor,project,pending,handover,next,other,"人员调整");assertEquals("PENDING",moved.status());assertEquals(2,moved.caseVersion());assertEquals(moved,service.reassignReview(actor,project,pending,handover,next,other,"人员调整"));
        assertTrue(service.myReviews(reviewActor,project,null,10).items().isEmpty());assertEquals("CANCELLED",service.reviewHistory(actor,project,caseId,null,10).items().stream().filter(r->r.id().equals(pending)).findFirst().orElseThrow().status());
        var cancel=UUID.randomUUID();assertEquals("CANCELLED",service.cancelReview(actor,project,next,cancel,"计划变化").status());assertEquals("CANCELLED",service.cancelReview(actor,project,next,cancel,"计划变化").status());
        assertThrows(TestManagementConflictException.class,()->service.submitReview(new TrustedRequestContext(other,tenant,"o"),project,next,UUID.randomUUID(),"APPROVED",""));
        assertEquals("人员调整",service.reviewTransitions(actor,project,caseId,pending).getFirst().reason());
        var concurrent=UUID.randomUUID();service.requestReview(actor,project,caseId,concurrent,2,reviewer);var gate=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {java.util.concurrent.Callable<Boolean> cancelReview=()->{gate.await();try{service.cancelReview(actor,project,concurrent,UUID.randomUUID(),"取消");return true;}catch(TestManagementConflictException conflict){return false;}};
            java.util.concurrent.Callable<Boolean> submit=()->{gate.await();try{service.submitReview(reviewActor,project,concurrent,UUID.randomUUID(),"APPROVED","");return true;}catch(TestManagementConflictException conflict){return false;}};
            var a=pool.submit(cancelReview);var b=pool.submit(submit);gate.countDown();assertNotEquals(a.get(),b.get());
        }catch(Exception failure){throw new AssertionError(failure);}finally{pool.shutdownNow();}

        access.revoke(reviewer,project);assertThrows(ProjectAccessDeniedException.class,()->service.myReviews(reviewActor,project,null,10));assertThrows(ProjectAccessDeniedException.class,()->service.myReview(reviewActor,project,reviewId));
    }
}
