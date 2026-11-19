package com.yunect.devflow.test.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class TestManagementServiceTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("tests_test").withUsername("tests_test").withPassword("test_password");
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
        assertEquals(blocked, service.executeAssignment(testerContext, project, blockedId, blockedRun, "BLOCKED", "环境不可用"));
        assertEquals(1, service.myAssignments(testerContext, project).size());
        var secondBlockedRun = UUID.randomUUID();
        service.executeAssignment(testerContext, project, blockedId, secondBlockedRun, "BLOCKED", "依赖未就绪");
        assertEquals(secondBlockedRun, service.executeAssignment(testerContext, project, blockedId, blockedRun, "BLOCKED", "环境不可用").executionId());
        assertEquals("COMPLETED", service.executeAssignment(testerContext, project, blockedId, UUID.randomUUID(), "PASS", "实际通过").status());
        assertEquals("COMPLETED", service.executeAssignment(testerContext, project, blockedId, blockedRun, "BLOCKED", "环境不可用").status());
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(ds);
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM test_assignment_execution_links WHERE assignment_id=?", Integer.class, blockedId.toString()));
        var standalone = UUID.randomUUID(); service.execute(testerContext, project, id, standalone, 2, "PASS", "原有执行");
        var anotherAssignment=UUID.randomUUID(); service.assign(managerContext, project, id, anotherAssignment, 2, tester, null);
        assertThrows(TestManagementConflictException.class, () -> service.executeAssignment(testerContext, project, anotherAssignment, standalone, "PASS", "原有执行"));
        assertThrows(IllegalArgumentException.class, () -> service.assign(managerContext, project, id, UUID.randomUUID(), 1, new SubjectRef("issuer", "not-tester", true), null));
        access.revoke(tester, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.myAssignments(testerContext, project));
    }

    @Test void pagesCasesWithoutDuplicatesAndEnforcesProjectAccess() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        TestManagementSchemaMigrator.migrate(ds);
        var subject = new SubjectRef("issuer", "pager", true); var tenant = new TenantId("paging"); var project = new ProjectRef(tenant, "p");
        var actor = new TrustedRequestContext(subject, tenant, "request"); var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(subject, project, Set.of(ProjectAction.VIEW, ProjectAction.MANAGE_TEST_CASES));
        var service = new TestManagementService(ds, access, (a,p,id,v) -> {});
        for (int i=1; i<=5; i++) service.create(actor, project, new UUID(0,i), "用例"+i, "步骤", "预期", null, null);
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
}
