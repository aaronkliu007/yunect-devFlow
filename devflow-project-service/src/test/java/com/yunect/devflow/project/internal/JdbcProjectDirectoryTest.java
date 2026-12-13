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
    @Test void projectPageRejectsGrantRevokedAfterListing() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);
        var tenant=new TenantId("page-revoke");var actor=new SubjectRef("issuer","page-revoke-user",true);var ctx=new TrustedRequestContext(actor,tenant,"revoke-test");
        TenantRegistryPort registry=id->Optional.of(new TenantRecord(id,"中心",TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));
        TenantMembershipPort members=(who,id)->true;TenantAdministrationPort admins=(who,id)->{};
        var underlying=new JdbcProjectAccessService(ds,new TenantBoundaryGuard(),registry,members);var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);
        var revokeDuringRead=new ProjectAccessPort(){
            @Override public void requireAccess(TrustedRequestContext c,ProjectRef p,ProjectAction action){underlying.requireAccess(c,p,action);}
            @Override public void requireAccessAll(TrustedRequestContext c,java.util.List<ProjectRef> projects,ProjectAction action){
                jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action='VIEW'",tenant.value(),"p-b",actor.issuer(),actor.subject());
                underlying.requireAccessAll(c,projects,action);
            }
        };
        var directory=new JdbcProjectDirectory(ds,revokeDuringRead,registry,members,admins,new TenantBoundaryGuard(),underlying);
        directory.create(ctx,new ProjectRef(tenant,"p-a"),"项目 A");directory.create(ctx,new ProjectRef(tenant,"p-b"),"项目 B");
        assertThrows(ProjectAccessDeniedException.class,()->directory.listPage(ctx,tenant,null,100));
        assertEquals(java.util.List.of("p-a"),directory.listPage(ctx,tenant,null,100).items().stream().map(p->p.project().localId()).toList());
    }
    @Test void projectPagesOnlyContainAuthorizedProjectsAndContinueAfterTheLastId() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        ProjectSchemaMigrator.migrate(ds);
        var tenant = new TenantId("page-tenant");
        var alice = new SubjectRef("issuer", "page-alice", true);
        var bob = new SubjectRef("issuer", "page-bob", true);
        var ctx = new TrustedRequestContext(alice, tenant, "page-test");
        var bobContext = new TrustedRequestContext(bob, tenant, "page-test-bob");
        TenantRegistryPort registry = id -> Optional.of(new TenantRecord(id, "中心", TenantStatus.ACTIVE, Instant.EPOCH, Instant.EPOCH));
        TenantMembershipPort members = (who, id) -> true;
        TenantAdministrationPort admins = (who, id) -> {};
        var access = new JdbcProjectAccessService(ds, new TenantBoundaryGuard(), registry, members);
        var directory = new JdbcProjectDirectory(ds, access, registry, members, admins, new TenantBoundaryGuard(), access);
        for (var id : java.util.List.of("p-a", "p-b", "p-c")) directory.create(ctx, new ProjectRef(tenant, id), "同名项目");
        assertDoesNotThrow(()->directory.requireVisibleAll(ctx,java.util.List.of(new ProjectRef(tenant,"p-a"),new ProjectRef(tenant,"p-b"))));
        new org.springframework.jdbc.core.JdbcTemplate(ds).update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"missing-project",alice.issuer(),alice.subject(),"VIEW");
        assertThrows(ProjectAccessDeniedException.class,()->directory.requireVisibleAll(ctx,java.util.List.of(new ProjectRef(tenant,"p-a"),new ProjectRef(tenant,"missing-project"))));
        directory.replacePermissions(ctx, new ProjectRef(tenant, "p-b"), bob, Set.of(ProjectAction.VIEW), 0);
        var first = directory.listPage(ctx, tenant, null, 2);
        assertEquals(java.util.List.of("p-a", "p-b"), first.items().stream().map(p -> p.project().localId()).toList());
        assertEquals("p-b", first.nextCursor());
        var second = directory.listPage(ctx, tenant, first.nextCursor(), 2);
        assertEquals(java.util.List.of("p-c"), second.items().stream().map(p -> p.project().localId()).toList());
        assertNull(second.nextCursor());
        assertEquals(java.util.List.of("p-b"), directory.listPage(bobContext, tenant, null, 2).items().stream().map(p -> p.project().localId()).toList());
        directory.replacePermissions(ctx, new ProjectRef(tenant, "p-b"), bob, Set.of(), 1);
        assertTrue(directory.listPage(bobContext, tenant, null, 2).items().isEmpty());
        assertThrows(TenantAccessDeniedException.class, () -> directory.listPage(ctx, new TenantId("other"), null, 2));
        assertThrows(IllegalArgumentException.class, () -> directory.listPage(ctx, tenant, null, 0));
        assertThrows(IllegalArgumentException.class, () -> directory.listPage(ctx, tenant, "not/a/cursor", 2));
    }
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
        assertTrue(directory.memberPermissions(ctx, project, alice).permissions().contains(ProjectAction.LOG_TIME));
        assertTrue(directory.memberPermissions(ctx, project, alice).permissions().containsAll(Set.of(ProjectAction.VIEW_PROJECT_BASELINE, ProjectAction.MANAGE_PROJECT_BASELINE)));
        assertFalse(directory.memberPermissions(ctx, project, bob).permissions().contains(ProjectAction.VIEW_PROJECT_BASELINE));
        assertEquals("交付项目", directory.create(ctx, project, "交付项目").name());
        assertThrows(ProjectConflictException.class, () -> directory.create(ctx, project, "不同名称"));
        assertEquals(1, directory.list(ctx, tenant).size());
        assertTrue(directory.list(bobContext, tenant).isEmpty());
        assertThrows(ProjectAccessDeniedException.class, () -> directory.searchMembers(bobContext, project, ""));
        assertThrows(ProjectAccessDeniedException.class, () -> directory.memberPermissions(bobContext, project, alice));
        assertEquals(0, directory.memberPermissions(ctx, project, bob).revision());
        assertThrows(ProjectAccessDeniedException.class, () -> directory.replacePermissions(bobContext, project, alice, Set.of(ProjectAction.VIEW), 0));
        directory.replacePermissions(ctx, project, bob, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM), 0);
        var local=directory.grantedMembers(ctx,project,null,1);assertEquals(1,local.items().size());assertNotNull(local.nextCursor());assertTrue(local.items().getFirst().permissions().contains(ProjectAction.VIEW));assertTrue(local.items().getFirst().active());var next=directory.grantedMembers(ctx,project,local.nextCursor(),1);assertEquals(1,next.items().size());assertNotEquals(local.items().getFirst().subject(),next.items().getFirst().subject());assertThrows(ProjectAccessDeniedException.class,()->directory.grantedMembers(bobContext,project,null,10));
        assertEquals(java.util.Set.of("alice", "bob"), directory.searchMembers(ctx, project, "").members().stream().map(ProjectMemberChoice::subject).collect(java.util.stream.Collectors.toSet()));
        assertEquals(java.util.Set.of("alice"), directory.searchMembersForVerification(ctx, project, "").members().stream().map(ProjectMemberChoice::subject).collect(java.util.stream.Collectors.toSet()));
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
        assertFalse(directory.grantedMembers(ctx,project,null,50).items().stream().filter(member->member.subject().equals("bob")).findFirst().orElseThrow().active());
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
        var reduced = new java.util.HashSet<>(directory.memberPermissions(ctx, project, alice).permissions());
        reduced.remove(ProjectAction.VIEW_PROJECT_BASELINE); reduced.remove(ProjectAction.MANAGE_PROJECT_BASELINE);
        directory.replacePermissions(ctx, project, alice, reduced, 0);
        directory.create(ctx, project, "交付项目");
        assertFalse(directory.memberPermissions(ctx, project, alice).permissions().contains(ProjectAction.VIEW_PROJECT_BASELINE));
        allowed.set(false);
        assertThrows(TenantAccessDeniedException.class, () -> directory.list(ctx, tenant));
    }
}
