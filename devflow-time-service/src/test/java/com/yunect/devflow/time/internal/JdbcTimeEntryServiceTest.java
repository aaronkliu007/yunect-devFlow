package com.yunect.devflow.time.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.time.api.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcTimeEntryServiceTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("time_test").withUsername("time_test").withPassword("test_password");
    @Test void recordsIdempotentlyAndIsolatesPeopleAndProjects() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds); TimeSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var tenant = new TenantId("time-test"); var project = new ProjectRef(tenant, "p"); var otherProject = new ProjectRef(tenant, "other");
        var a = new SubjectRef("issuer", "Alice", true); var b = new SubjectRef("issuer", "alice", true);
        var ca = new TrustedRequestContext(a, tenant, "a"); var cb = new TrustedRequestContext(b, tenant, "b");
        access.grant(a, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.LOG_TIME));
        access.grant(b, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME));
        access.grant(a, otherProject, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME));
        var items = new JdbcWorkItemService(ds, access); var item = items.create(ca, new CreateWorkItemCommand(project, "开发"));
        var service = new JdbcTimeEntryService(ds, access, items);
        var id = UUID.randomUUID(); var date = LocalDate.of(2026, 11, 19);
        var command = new TimeEntryCommand(id, item.id(), date, new BigDecimal("1.50"), "研发", "实现功能");
        assertEquals(service.record(ca, project, command), service.record(ca, project, command));
        assertThrows(TimeEntryConflictException.class, () -> service.record(ca, project, new TimeEntryCommand(id, item.id(), date, BigDecimal.TWO, "研发", "实现功能")));
        assertEquals(1, service.mine(ca, project).size()); assertTrue(service.mine(cb, project).isEmpty());
        assertTrue(service.mine(ca, otherProject).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> service.record(ca, otherProject, command));
        var anotherTenant = new TenantId("other-tenant"); var foreign = new ProjectRef(anotherTenant, "p");
        assertThrows(TenantAccessDeniedException.class, () -> service.mine(ca, foreign));
        access.grant(b, project, Set.of(ProjectAction.VIEW));
        assertThrows(ProjectAccessDeniedException.class, () -> service.record(cb, project, command));
        access.grant(b, project, Set.of(ProjectAction.LOG_TIME));
        assertThrows(ProjectAccessDeniedException.class, () -> service.record(cb, project, command));
        access.revoke(a, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.mine(ca, project));
        assertThrows(ProjectAccessDeniedException.class, () -> service.record(ca, project, command));
    }
}
