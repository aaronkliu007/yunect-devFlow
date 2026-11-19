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

}
