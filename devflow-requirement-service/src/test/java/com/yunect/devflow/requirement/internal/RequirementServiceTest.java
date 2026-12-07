package com.yunect.devflow.requirement.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.requirement.api.*;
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
class RequirementServiceTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("requirements_test").withUsername("requirements_test").withPassword("test_password");

    @Test void readsFailClosedWhenProjectAccessIsRevokedDuringTheQuery() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        RequirementSchemaMigrator.migrate(ds);
        var tenant = new TenantId("read-revocation");
        var project = new ProjectRef(tenant, "project");
        var user = new SubjectRef("issuer", "reader", true);
        var actor = new TrustedRequestContext(user, tenant, "test");
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(user, project, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT));
        var store = new JdbcRequirementStore(ds);
        var author = new RequirementService(access, store);
        var id = UUID.randomUUID();
        author.create(actor, id, project, "Private requirement", "private details");
        author.appendConclusion(actor, project, id, 1, "Private conclusion", "source", UUID.randomUUID());
        var checks = new java.util.concurrent.atomic.AtomicInteger();
        var service = new RequirementService((context, scope, action) -> {
            if (checks.incrementAndGet() > 1) throw new ProjectAccessDeniedException("revoked");
            access.requireAccess(context, scope, action);
        }, store);
        java.util.List<Runnable> reads = java.util.List.of(
                () -> service.getVersion(actor, project, id, 1),
                () -> service.getCurrent(actor, project, id),
                () -> service.list(actor, project),
                () -> service.searchPage(actor, project, null, 10, ""),
                () -> service.history(actor, project, id),
                () -> service.historyPage(actor, project, id, null, 10),
                () -> service.conclusions(actor, project, id, null, 10));
        for (var read : reads) {
            checks.set(0);
            assertThrows(ProjectAccessDeniedException.class, read::run);
        }
    }

    @Test void searchesCurrentRequirementTitlesLiterallyWithinAuthorizedProject() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        RequirementSchemaMigrator.migrate(ds);
        var subject = new SubjectRef("issuer", "search", true);
        var tenant = new TenantId("search");
        var project = new ProjectRef(tenant, "p");
        var other = new ProjectRef(tenant, "other");
        var context = new TrustedRequestContext(subject, tenant, "request");
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(subject, project, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT));
        access.grant(subject, other, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT));
        var service = new RequirementService(access, new JdbcRequirementStore(ds));
        service.create(context, new UUID(1, 1), project, "客户100%授权", "描述");
        service.create(context, new UUID(1, 2), project, "客户100X授权", "描述");
        service.create(context, new UUID(1, 3), project, "客户100%核验", "描述");
        service.create(context, new UUID(1, 4), other, "客户100%其他项目", "描述");
        var first = service.searchPage(context, project, null, 1, "100%");
        assertEquals(1, first.items().size());
        assertEquals("客户100%授权", first.items().getFirst().title());
        var second = service.searchPage(context, project, first.nextCursor(), 1, "100%");
        assertEquals("客户100%核验", second.items().getFirst().title());
        assertNull(second.nextCursor());
        assertThrows(IllegalArgumentException.class, () -> service.searchPage(context, project, null, 1, "x".repeat(121)));
        access.revoke(subject, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.searchPage(context, project, first.nextCursor(), 1, "100%"));
    }

    @Test void pagesVersionHistoryInDescendingOrderAndRechecksAccess() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        RequirementSchemaMigrator.migrate(ds);
        var subject = new SubjectRef("issuer", "history", true);
        var tenant = new TenantId("history");
        var project = new ProjectRef(tenant, "p");
        var context = new TrustedRequestContext(subject, tenant, "request");
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(subject, project, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT));
        var service = new RequirementService(access, new JdbcRequirementStore(ds));
        var id = UUID.randomUUID();
        service.create(context, id, project, "v1", "content");
        for (int i = 1; i <= 100; i++) service.revise(context, id, project, i, "v" + (i + 1), "content");
        var first = service.historyPage(context, project, id, null, 100);
        assertEquals(100, first.items().size());
        assertEquals(101, first.items().getFirst().version());
        assertEquals(2L, first.nextBefore());
        var second = service.historyPage(context, project, id, first.nextBefore(), 100);
        assertEquals(1, second.items().size());
        assertEquals(1, second.items().getFirst().version());
        assertNull(second.nextBefore());
        assertThrows(IllegalArgumentException.class, () -> service.historyPage(context, project, id, 0L, 100));
        access.revoke(subject, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.historyPage(context, project, id, first.nextBefore(), 100));
    }

    @Test void pagesAllRequirementsAndChecksProjectAccessOnEveryPage() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        RequirementSchemaMigrator.migrate(ds);
        var subject = new SubjectRef("issuer", "paging", true);
        var tenant = new TenantId("paging");
        var project = new ProjectRef(tenant, "project");
        var context = new TrustedRequestContext(subject, tenant, "request");
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(subject, project, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT));
        var service = new RequirementService(access, new JdbcRequirementStore(ds));
        for (int i = 0; i < 101; i++) service.create(context, new UUID(0, i + 1), project, "需求" + i, "内容");
        var first = service.listPage(context, project, null, 100);
        assertEquals(100, first.items().size());
        assertNotNull(first.nextCursor());
        var second = service.listPage(context, project, first.nextCursor(), 100);
        assertEquals(1, second.items().size());
        assertNull(second.nextCursor());
        assertNotEquals(first.items().getLast().id(), second.items().getFirst().id());
        assertThrows(IllegalArgumentException.class, () -> service.listPage(context, project, null, 101));
        access.revoke(subject, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.listPage(context, project, first.nextCursor(), 100));
    }

    @Test void listsCurrentProjectRequirementsAndHistoryWithoutAi() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        RequirementSchemaMigrator.migrate(ds);
        var person = new SubjectRef("issuer", "editor", true);
        var tenant = new TenantId("independent");
        var project = new ProjectRef(tenant, "p1");
        var otherProject = new ProjectRef(tenant, "p2");
        var context = new TrustedRequestContext(person, tenant, "request");
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(person, project, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT));
        var service = new RequirementService(access, new JdbcRequirementStore(ds));
        var id = UUID.randomUUID();
        service.create(context, id, project, "原需求", "第一版");
        service.revise(context, id, project, 1, "更新需求", "第二版");
        assertEquals("更新需求", service.list(context, project).getFirst().title());
        assertEquals(2, service.history(context, project, id).size());
        assertThrows(ProjectAccessDeniedException.class, () -> service.list(context, otherProject));
        access.revoke(person, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.history(context, project, id));
    }

    @Test void storesImmutableVersionsAndChecksAccessOnEveryRead() {
        var dataSource = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        RequirementSchemaMigrator.migrate(dataSource);
        var subject = new SubjectRef("issuer", "alice", true);
        var context = new TrustedRequestContext(subject, new TenantId("a"), "request");
        var project = new ProjectRef(new TenantId("a"), "project");
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(subject, project, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT));
        var service = new RequirementService(access, new JdbcRequirementStore(dataSource));
        var id = UUID.randomUUID();
        var first = service.create(context, id, project, "需求标题", "原始内容");
        assertEquals(first, service.create(context, id, project, "需求标题", "原始内容"));
        assertThrows(RuntimeException.class, () -> service.create(context, id, project, "不同标题", "原始内容"));
        var second = service.revise(context, id, project, 1, "需求标题", "修改内容");
        assertEquals(1, first.version());
        assertEquals(2, second.version());
        assertEquals("原始内容", service.getVersion(context, project, id, 1).description());
        assertThrows(RuntimeException.class, () -> service.revise(context, id, project, 1, "标题", "冲突"));
        var other = new TrustedRequestContext(subject, new TenantId("b"), "other");
        assertThrows(RuntimeException.class, () -> service.getVersion(other, project, id, 1));
        assertThrows(RuntimeException.class, () -> service.getVersion(context, new ProjectRef(new TenantId("a"), "other"), id, 1));
    }

    @Test void conclusionIsVersionedAuditedAndScopedToTheAuthorizedProject() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        RequirementSchemaMigrator.migrate(ds);
        var person = new SubjectRef("issuer", "product", true);
        var tenant = new TenantId("conclusion");
        var project = new ProjectRef(tenant, "project");
        var other = new ProjectRef(tenant, "other");
        var context = new TrustedRequestContext(person, tenant, "request");
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(person, project, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT));
        access.grant(person, other, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT));
        var service = new RequirementService(access, new JdbcRequirementStore(ds));
        var id = UUID.randomUUID();
        service.create(context, id, project, "需求", "原内容");
        var requestId = UUID.randomUUID();
        var version = service.appendConclusion(context, project, id, 1, "客户确认", "2026-11-19 业务会议", requestId);
        assertEquals(version, service.appendConclusion(context, project, id, 1, "客户确认", "2026-11-19 业务会议", requestId));
        assertThrows(RequirementConflictException.class, () -> service.appendConclusion(context, project, id, 1, "不同内容", "2026-11-19 业务会议", requestId));
        assertEquals("原内容\n\n业务结论：\n客户确认", version.description());
        var page = service.conclusions(context, project, id, null, 100);
        assertEquals(1, page.items().size());
        var entry = page.items().getFirst();
        assertEquals(2, entry.version());
        assertEquals("客户确认", entry.body());
        assertEquals("2026-11-19 业务会议", entry.source());
        assertEquals("issuer", entry.actorIssuer());
        assertEquals("product", entry.actorSubject());
        assertNotNull(entry.occurredAt());
        assertThrows(RequirementConflictException.class, () -> service.appendConclusion(context, project, id, 1, "过期数据", "", UUID.randomUUID()));
        assertEquals(2, service.getCurrent(context, project, id).version());
        assertEquals(1, service.conclusions(context, project, id, null, 100).items().size());
        assertThrows(IllegalArgumentException.class, () -> service.appendConclusion(context, project, id, 2, "超".repeat(100000), "", UUID.randomUUID()));
        assertEquals(2, service.getCurrent(context, project, id).version());
        var concurrencyId = UUID.randomUUID();
        var concurrencyRequest = UUID.randomUUID();
        service.create(context, concurrencyId, project, "并发需求", "原内容");
        var start = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var firstCall = pool.submit(() -> { start.await(); return service.appendConclusion(context, project, concurrencyId, 1, "并发确认", "", concurrencyRequest); });
            var secondCall = pool.submit(() -> { start.await(); return service.appendConclusion(context, project, concurrencyId, 1, "并发确认", "", concurrencyRequest); });
            start.countDown();
            assertEquals(firstCall.get(20, java.util.concurrent.TimeUnit.SECONDS), secondCall.get(20, java.util.concurrent.TimeUnit.SECONDS));
        } catch (Exception e) { fail(e); } finally { pool.shutdownNow(); }
        assertEquals(1, service.conclusions(context, project, concurrencyId, null, 100).items().size());
        assertThrows(RequirementConflictException.class, () -> service.appendConclusion(context, project, id, 2, "复用其他请求", "", concurrencyRequest));
        assertEquals(2, service.getCurrent(context, project, id).version());
        var otherPerson = new SubjectRef("issuer", "another", true);
        access.grant(otherPerson, project, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT));
        var otherContext = new TrustedRequestContext(otherPerson, tenant, "other");
        assertThrows(RequirementConflictException.class, () -> service.appendConclusion(otherContext, project, id, 1, "客户确认", "2026-11-19 业务会议", requestId));
        service.appendConclusion(context, project, id, 2, "第二条", "", UUID.randomUUID());
        var first = service.conclusions(context, project, id, null, 1);
        assertEquals(3, first.items().getFirst().version());
        assertEquals(3, first.nextBefore());
        assertEquals(2, service.conclusions(context, project, id, first.nextBefore(), 1).items().getFirst().version());
        assertTrue(service.conclusions(context, other, id, null, 100).items().isEmpty());
        access.revoke(person, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.conclusions(context, project, id, null, 100));
        assertThrows(ProjectAccessDeniedException.class, () -> service.appendConclusion(context, project, id, 2, "无权", "", requestId));
    }

}
