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
    @Test void upgradePreservesOriginalTimeEntryAndItsIdempotentRetry() {
        try (var oldDb = new MySQLContainer("mysql:8.4.13").withDatabaseName("time_upgrade").withUsername("time_upgrade").withPassword("test_password")) {
            oldDb.start(); var ds = new DriverManagerDataSource(oldDb.getJdbcUrl(), oldDb.getUsername(), oldDb.getPassword());
            WorkItemSchemaMigrator.migrate(ds);
            org.flywaydb.core.Flyway.configure().dataSource(ds).locations("classpath:db/migration/time").table("flyway_time_schema_history").baselineOnMigrate(true).baselineVersion("0").target("1").load().migrate();
            var access = new InMemoryProjectAccessService(new TenantBoundaryGuard()); var tenant = new TenantId("upgrade"); var project = new ProjectRef(tenant, "p");
            var alice = new SubjectRef("issuer", "alice", true); var ctx = new TrustedRequestContext(alice, tenant, "req");
            access.grant(alice, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME, ProjectAction.CREATE_WORK_ITEM));
            var items = new JdbcWorkItemService(ds, access); var item = items.create(ctx, new CreateWorkItemCommand(project, "原有任务"));
            var id = UUID.randomUUID(); var date = LocalDate.of(2026, 11, 19);
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            for (String value : java.util.List.of(tenant.value(), project.localId(), alice.issuer(), alice.subject(), id.toString())) { var bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8); digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array()); digest.update(bytes); }
            var key = java.util.HexFormat.of().formatHex(digest.digest());
            new org.springframework.jdbc.core.JdbcTemplate(ds).update("INSERT INTO time_entries VALUES (?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", key, tenant.value(), project.localId(), alice.issuer(), alice.subject(), id.toString(), item.id().value().toString(), date, new BigDecimal("1.50"), "研发", "原数据");
            TimeSchemaMigrator.migrate(ds);
            var service = new JdbcTimeEntryService(ds, access, items); var initial = new TimeEntryCommand(id, item.id(), date, new BigDecimal("1.50"), "研发", "原数据");
            assertEquals(1, service.record(ctx, project, initial).version());
            service.correct(ctx, project, id, 1, new TimeEntryCorrection(date, BigDecimal.TWO, "研发", "修改", "补充"));
            assertEquals(2, service.record(ctx, project, initial).version());
        } catch (java.security.NoSuchAlgorithmException ex) { throw new AssertionError(ex); }
    }
    @Test void pagesAndSummaryRespectProjectScopeAndExplicitManagerPermission() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds); TimeSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard()); var tenant = new TenantId("time-report");
        var project = new ProjectRef(tenant, "p"); var alice = new SubjectRef("issuer", "alice", true); var bob = new SubjectRef("issuer", "bob", true);
        var ca = new TrustedRequestContext(alice, tenant, "a"); var cb = new TrustedRequestContext(bob, tenant, "b");
        access.grant(alice, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME, ProjectAction.CREATE_WORK_ITEM));
        access.grant(bob, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME));
        var items = new JdbcWorkItemService(ds, access); var item = items.create(ca, new CreateWorkItemCommand(project, "任务"));
        var service = new JdbcTimeEntryService(ds, access, items); var date = LocalDate.of(2026, 11, 19);
        for (int i = 0; i < 3; i++) service.record(ca, project, new TimeEntryCommand(UUID.randomUUID(), item.id(), date, BigDecimal.ONE, "研发", ""));
        var id = UUID.randomUUID(); service.record(cb, project, new TimeEntryCommand(id, item.id(), date, BigDecimal.TWO, "测试", ""));
        assertThrows(ProjectAccessDeniedException.class, () -> service.correctProject(ca, project, id, "issuer", "bob", 1, new TimeEntryCorrection(date, new BigDecimal("2.50"), "测试", "", "负责人核实")));
        var filter = new TimeEntryFilter(date, date, null, null, null);
        assertThrows(ProjectAccessDeniedException.class, () -> service.projectPage(ca, project, filter, null, 2));
        assertThrows(ProjectAccessDeniedException.class, () -> service.summary(ca, project, filter));
        var page = service.myPage(ca, project, filter, null, 2);
        assertEquals(2, page.items().size()); assertNotNull(page.nextCursor());
        assertEquals(1, service.myPage(ca, project, filter, page.nextCursor(), 2).items().size());
        assertThrows(IllegalArgumentException.class, () -> service.myPage(cb, project, filter, page.nextCursor(), 2));
        access.grant(alice, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME, ProjectAction.CREATE_WORK_ITEM, ProjectAction.VIEW_PROJECT_TIME, ProjectAction.MANAGE_PROJECT_TIME));
        assertEquals(4, service.summary(ca, project, filter).entryCount());
        assertEquals(new BigDecimal("5.00"), service.summary(ca, project, filter).hours());
        var adjusted = service.correctProject(ca, project, id, "issuer", "bob", 1, new TimeEntryCorrection(date, new BigDecimal("2.50"), "测试", "", "负责人核实"));
        assertEquals(2, adjusted.version()); assertEquals("alice", service.projectHistory(ca, project, id, "issuer", "bob").getFirst().actorSubject());
        assertEquals(new BigDecimal("5.50"), service.summary(ca, project, filter).workItems().getFirst().hours());
        assertEquals(2, service.summary(ca, project, filter).activities().size());
        assertEquals(new BigDecimal("2.50"), service.summary(ca, project, new TimeEntryFilter(date, date, item.id().value(), "issuer", "bob")).hours());
        assertEquals(1, service.projectPage(ca, project, new TimeEntryFilter(date, date, item.id().value(), "issuer", "bob"), null, 10).items().size());
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryFilter(date.plusDays(1), date, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryFilter(date, date, null, "issuer", null));
        service.voidProject(ca, project, id, "issuer", "bob", 2, "重复");
        assertEquals("重复", service.projectHistory(ca, project, id, "issuer", "bob").getLast().reason());
        assertThrows(ProjectAccessDeniedException.class, () -> service.projectHistory(cb, project, id, "issuer", "bob"));
        assertEquals(3, service.summary(ca, project, filter).entryCount());
        assertEquals(new BigDecimal("3.00"), service.summary(ca, project, filter).hours());
        assertEquals(2, service.projectPage(ca, project, filter, null, 2).items().size());
        access.revoke(alice, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.summary(ca, project, filter));
    }
    @Test void correctionsAreVersionedAuditedAndDoNotBreakCreateRetries() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds); TimeSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var tenant = new TenantId("time-corrections"); var project = new ProjectRef(tenant, "p");
        var alice = new SubjectRef("issuer", "alice", true); var bob = new SubjectRef("issuer", "bob", true);
        var ca = new TrustedRequestContext(alice, tenant, "a"); var cb = new TrustedRequestContext(bob, tenant, "b");
        access.grant(alice, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME, ProjectAction.CREATE_WORK_ITEM));
        access.grant(bob, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME));
        var items = new JdbcWorkItemService(ds, access); var item = items.create(ca, new CreateWorkItemCommand(project, "任务"));
        var service = new JdbcTimeEntryService(ds, access, items); var id = UUID.randomUUID(); var date = LocalDate.of(2026,11,19);
        var initial = new TimeEntryCommand(id, item.id(), date, new BigDecimal("1.50"), "研发", "接口");
        service.record(ca, project, initial);
        var edit = new TimeEntryCorrection(date, new BigDecimal("2.00"), "研发", "接口实现", "补充遗漏");
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryCorrection(date, BigDecimal.ONE, "研发", "", " "));
        var updated = service.correct(ca, project, id, 1, edit);
        assertEquals(2, updated.version()); assertEquals(new BigDecimal("2.00"), updated.hours());
        assertEquals(updated, service.record(ca, project, initial));
        assertThrows(TimeEntryConflictException.class, () -> service.correct(ca, project, id, 1, edit));
        assertThrows(IllegalArgumentException.class, () -> service.correct(cb, project, id, 2, edit));
        var history = service.history(ca, project, id);
        assertEquals(1, history.size()); assertEquals("补充遗漏", history.getFirst().reason());
        assertEquals(new BigDecimal("1.50"), history.getFirst().previousHours());
        var cancelled = service.voidEntry(ca, project, id, 2, "重复登记");
        assertTrue(cancelled.voided()); assertEquals(3, cancelled.version());
        assertThrows(TimeEntryConflictException.class, () -> service.correct(ca, project, id, 3, edit));
        assertEquals(2, service.history(ca, project, id).size());
        assertEquals(cancelled, service.record(ca, project, initial));
        access.revoke(alice, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.history(ca, project, id));
    }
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
