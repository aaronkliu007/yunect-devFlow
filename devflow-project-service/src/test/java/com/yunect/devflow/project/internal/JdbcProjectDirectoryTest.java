package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcProjectDirectoryTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("project_dir_test").withUsername("project_dir_test").withPassword("test_password");
    @Test void projectCreationAndGrantsAreAuthorizedAuditedAndScoped() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        ProjectSchemaMigrator.migrate(ds);
        var tenant = new TenantId("a");
        var alice = new SubjectRef("issuer", "alice", true);
        var bob = new SubjectRef("issuer", "bob", true);
        var ctx = new TrustedRequestContext(alice, tenant, "r");
        var bobContext = new TrustedRequestContext(bob, tenant, "r2");
        var allowed = new AtomicBoolean(false);
        var bobActive = new AtomicBoolean(true);
        TenantRegistryPort registry = id -> Optional.of(new TenantRecord(id, "中心", TenantStatus.ACTIVE, Instant.EPOCH, Instant.EPOCH));
        TenantMembershipPort members = (who, id) -> allowed.get() && (!who.equals(bob) || bobActive.get());
        TenantAdministrationPort admins = (who, id) -> { if (!allowed.get() || !who.subject().equals(alice)) throw new TenantAccessDeniedException("not admin"); };
        var access = new JdbcProjectAccessService(ds, new TenantBoundaryGuard(), registry, members);
        var directory = new JdbcProjectDirectory(ds, access, registry, members, admins, new TenantBoundaryGuard(), access);
        var project = new ProjectRef(tenant, "delivery-1");
        assertThrows(TenantAccessDeniedException.class, () -> directory.create(ctx, project, "交付项目"));
        allowed.set(true);
        assertEquals("交付项目", directory.create(ctx, project, "交付项目").name());
        assertEquals("交付项目", directory.create(ctx, project, "交付项目").name());
        assertThrows(ProjectConflictException.class, () -> directory.create(ctx, project, "不同名称"));
        assertEquals(1, directory.list(ctx, tenant).size());
        assertTrue(directory.list(bobContext, tenant).isEmpty());
        assertThrows(ProjectAccessDeniedException.class, () -> directory.searchMembers(bobContext, project, ""));
        assertThrows(ProjectAccessDeniedException.class, () -> directory.memberPermissions(bobContext, project, alice));
        assertEquals(0, directory.memberPermissions(ctx, project, bob).revision());
        assertThrows(ProjectAccessDeniedException.class, () -> directory.replacePermissions(bobContext, project, alice, Set.of(ProjectAction.VIEW), 0));
        directory.replacePermissions(ctx, project, bob, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM), 0);
        assertEquals(java.util.Set.of("alice", "bob"), directory.searchMembers(ctx, project, "").members().stream().map(ProjectMemberChoice::subject).collect(java.util.stream.Collectors.toSet()));
        assertEquals("bob", directory.searchMembers(bobContext, project, "bob").members().getFirst().subject());
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(ds);
        for (int i = 0; i < 21; i++) jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), project.localId(), "issuer", "candidate-" + i, "VIEW");
        jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), project.localId(), "issuer", "literal_%", "VIEW");
        var many = directory.searchMembers(ctx, project, "candidate-");
        assertEquals(20, many.members().size()); assertTrue(many.incomplete());
        assertEquals("literal_%", directory.searchMembers(ctx, project, "_%").members().getFirst().subject());
        assertThrows(ProjectPermissionsConflictException.class, () -> directory.replacePermissions(ctx, project, bob, Set.of(ProjectAction.VIEW), 0));
        directory.replacePermissions(ctx, project, bob, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM), 1);
        assertEquals(1, directory.list(bobContext, tenant).size());
        assertEquals(1, directory.history(ctx, project).size());
        assertEquals(Set.of(), directory.history(ctx, project).getFirst().previousPermissions());
        assertEquals(Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM), directory.history(ctx, project).getFirst().permissions());
        bobActive.set(false);
        assertTrue(directory.searchMembers(ctx, project, "bob").members().isEmpty());
        assertThrows(TenantAccessDeniedException.class, () -> directory.list(bobContext, tenant));
        assertThrows(IllegalArgumentException.class, () -> directory.replacePermissions(ctx, project, bob, Set.of(ProjectAction.VIEW), 1));
        directory.replacePermissions(ctx, project, bob, Set.of(), 1);
        bobActive.set(true);
        assertTrue(directory.list(bobContext, tenant).isEmpty());
        assertEquals(2, directory.history(ctx, project).size());
        var otherTenant = new TenantId("b");
        var otherContext = new TrustedRequestContext(alice, otherTenant, "other");
        directory.create(otherContext, new ProjectRef(otherTenant, "delivery-1"), "另一个中心项目");
        assertEquals("交付项目", directory.list(ctx, tenant).getFirst().name());
        assertEquals("另一个中心项目", directory.list(otherContext, otherTenant).getFirst().name());
        assertThrows(IllegalArgumentException.class, () -> directory.replacePermissions(ctx, project, alice, Set.of(ProjectAction.VIEW), 0));
        allowed.set(false);
        assertThrows(TenantAccessDeniedException.class, () -> directory.list(ctx, tenant));
    }
}
