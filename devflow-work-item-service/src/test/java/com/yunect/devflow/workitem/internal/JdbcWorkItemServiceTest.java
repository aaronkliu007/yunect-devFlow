package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcWorkItemServiceTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("work_item_test").withUsername("work_item_test").withPassword("test_password");

    @Test void persistsIdempotentlyAndChecksCurrentProjectPermission() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var subject = new SubjectRef("issuer", "alice", true);
        var tenant = new TenantId("tenant-a");
        var project = new ProjectRef(tenant, "project");
        var context = new TrustedRequestContext(subject, tenant, "request");
        access.grant(subject, project, Set.of(ProjectAction.CREATE_WORK_ITEM, ProjectAction.VIEW));
        var service = new JdbcWorkItemService(ds, access);
        var id = new WorkItemId(UUID.randomUUID());
        var command = new CreateWorkItemCommand(project, "交付任务");
        assertEquals(service.create(context, id, command), service.create(context, id, command));
        assertEquals(1, new JdbcWorkItemService(ds, access).list(context, project).size());
        assertThrows(RuntimeException.class, () -> service.create(context, id, new CreateWorkItemCommand(project, "不同内容")));
        var otherSubject = new SubjectRef("issuer", "bob", true);
        access.grant(otherSubject, project, Set.of(ProjectAction.CREATE_WORK_ITEM));
        assertThrows(WorkItemConflictException.class, () -> service.create(new TrustedRequestContext(otherSubject, tenant, "bob"), id, command));
        var other = new ProjectRef(new TenantId("tenant-b"), "project");
        var otherContext = new TrustedRequestContext(subject, other.tenantId(), "other");
        assertThrows(ProjectAccessDeniedException.class, () -> service.list(otherContext, other));
        access.grant(subject, other, Set.of(ProjectAction.CREATE_WORK_ITEM, ProjectAction.VIEW));
        var otherItem = service.create(otherContext, id, new CreateWorkItemCommand(other, "另一租户的任务"));
        assertEquals("另一租户的任务", otherItem.title());
        assertEquals("交付任务", service.list(context, project).getFirst().title());
        assertEquals("另一租户的任务", service.list(otherContext, other).getFirst().title());
        access.revoke(subject, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.list(context, project));
    }
}
