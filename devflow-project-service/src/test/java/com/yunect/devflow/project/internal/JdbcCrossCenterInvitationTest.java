package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcCrossCenterInvitationTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("invite_test").withUsername("invite_test").withPassword("test_password");
    @Test void managedInvitationsPageUsesStableCursorAndChecksProjectPermission() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);
        var owner=new TenantId("paging-owner");var home=new TenantId("paging-home");var user=new SubjectRef("issuer","manager",true);var manager=new TrustedRequestContext(user,owner,"r");var project=new ProjectRef(owner,"p");
        TenantRegistryPort tenants=id->Optional.of(new TenantRecord(id,"中心",TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));TenantMembershipPort members=(subject,tenant)->true;var guard=new TenantBoundaryGuard();var access=new JdbcProjectAccessService(ds,guard,tenants,members);TenantAdministrationPort admins=(ctx,id)->{};new JdbcProjectDirectory(ds,access,tenants,members,admins,guard,access).create(manager,project,"项目");
        var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);for(int i=1;i<=3;i++)jdbc.update("INSERT INTO project_invitations VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6)+INTERVAL 1 DAY,'REVOKED',?,?,?)",owner.value(),project.localId(),String.format("00000000-0000-0000-0000-%012d",i),"iss","user"+i,home.value(),"VIEW",user.issuer(),user.subject(),java.time.LocalDateTime.of(2026,1,1,0,0));
        var service=new JdbcProjectInvitationService(ds,access,tenants,members,guard);var first=service.managedPage(manager,project,null,2);assertEquals(2,first.items().size());assertNotNull(first.nextCursor());var second=service.managedPage(manager,project,first.nextCursor(),2);assertEquals(1,second.items().size());assertNull(second.nextCursor());assertEquals(3,java.util.stream.Stream.concat(first.items().stream(),second.items().stream()).map(ProjectInvitation::id).distinct().count());
        var unprivileged=new TrustedRequestContext(new SubjectRef("issuer","other",true),owner,"x");assertThrows(ProjectAccessDeniedException.class,()->service.managedPage(unprivileged,project,null,2));assertThrows(IllegalArgumentException.class,()->service.managedPage(manager,project,null,101));
    }
    @Test void acceptedInviteGrantsOnlySpecifiedProjectAndStopsOnRevocationOrHomeDeactivation() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        ProjectSchemaMigrator.migrate(ds);
        var owner = new TenantId("owner"); var home = new TenantId("home");
        var alice = new SubjectRef("issuer", "alice", true); var bob = new SubjectRef("issuer", "bob", true);
        var manager = new TrustedRequestContext(alice, owner, "m"); var recipient = new TrustedRequestContext(bob, home, "r");
        var project = new ProjectRef(owner, "delivery");
        var homeEnabled = new AtomicBoolean(true);
        TenantRegistryPort tenants = id -> Optional.of(new TenantRecord(id, "中心", id.equals(home) && !homeEnabled.get() ? TenantStatus.SUSPENDED : TenantStatus.ACTIVE, Instant.EPOCH, Instant.EPOCH));
        TenantMembershipPort members = (subject, tenant) -> (subject.equals(alice) && tenant.equals(owner)) || (subject.equals(bob) && tenant.equals(home) && homeEnabled.get());
        var guard = new TenantBoundaryGuard();
        var guests = new JdbcProjectGuestEligibility(ds, tenants, members);
        var access = new JdbcProjectAccessService(ds, guard, tenants, members, guests);
        TenantAdministrationPort admins = (ctx, tenant) -> { if (!ctx.subject().equals(alice) || !tenant.equals(owner)) throw new TenantAccessDeniedException("denied"); };
        var directory = new JdbcProjectDirectory(ds, access, tenants, members, admins, guard, access);
        directory.create(manager, project, "交付项目");
        var invitations = new JdbcProjectInvitationService(ds, access, tenants, members, guard);
        var id = UUID.randomUUID();
        var expiry = Instant.now().plusSeconds(3600);
        var invite = invitations.invite(manager, project, id, bob, home, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.VERIFY_DEFECT), expiry);
        var otherProject = new ProjectRef(owner, "other-page");
        directory.create(manager, otherProject, "第二项目");
        var otherId = id; // Invitation IDs are only unique within a project.
        invitations.invite(manager, otherProject, otherId, bob, home, Set.of(ProjectAction.VIEW), expiry);
        var firstPage = invitations.incomingPage(recipient, home, null, 1);
        assertEquals(project, firstPage.items().getFirst().project());
        assertNotNull(firstPage.nextCursor());
        var secondPage = invitations.incomingPage(recipient, home, firstPage.nextCursor(), 1);
        assertEquals(otherProject, secondPage.items().getFirst().project());
        assertNull(secondPage.nextCursor());
        assertThrows(TenantAccessDeniedException.class, () -> invitations.incomingPage(recipient, owner, null, 1));
        assertThrows(IllegalArgumentException.class, () -> invitations.incomingPage(recipient, home, null, 101));
        invitations.revoke(manager, otherProject, otherId);
        assertEquals(InvitationStatus.PENDING, invite.status());
        assertEquals(1, invitations.managed(manager, project).size());
        assertEquals(invite, invitations.invite(manager, project, id, bob, home, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.VERIFY_DEFECT), expiry));
        assertThrows(ProjectInvitationConflictException.class, () -> invitations.invite(manager, project, UUID.randomUUID(), bob, home, Set.of(ProjectAction.VIEW), expiry));
        assertFalse(guests.allows(bob, project, ProjectAction.VIEW));
        assertEquals(1, invitations.incoming(recipient, home).size());
        var wrong = new TrustedRequestContext(new SubjectRef("issuer", "mallory", true), home, "wrong");
        assertThrows(TenantAccessDeniedException.class, () -> invitations.accept(wrong, project, id));
        assertEquals(InvitationStatus.ACCEPTED, invitations.accept(recipient, project, id).status());
        assertEquals("bob", directory.searchMembers(manager, project, "bob").members().getFirst().subject());
        assertEquals("bob", directory.searchMembersForVerification(manager, project, "bob").members().getFirst().subject());
        assertEquals(InvitationStatus.ACCEPTED, invitations.accept(recipient, project, id).status());
        var guestContext = new TrustedRequestContext(bob, owner, "guest");
        assertDoesNotThrow(() -> access.requireAccess(guestContext, project, ProjectAction.VIEW));
        assertEquals("交付项目", directory.get(guestContext, project).name());
        assertEquals("alice", directory.searchMembers(guestContext, project, "alice").members().getFirst().subject());
        assertDoesNotThrow(() -> access.requireAccess(guestContext, project, ProjectAction.CREATE_WORK_ITEM));
        assertThrows(ProjectAccessDeniedException.class, () -> access.requireAccess(guestContext, project, ProjectAction.MANAGE_PROJECT));
        assertThrows(ProjectAccessDeniedException.class, () -> access.requireAccess(guestContext, new ProjectRef(owner, "other"), ProjectAction.VIEW));
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(ds);
        jdbc.update("UPDATE project_invitations SET expires_at=UTC_TIMESTAMP(6) - INTERVAL 1 SECOND WHERE id=?", id.toString());
        assertTrue(invitations.incoming(recipient, home).isEmpty());
        assertTrue(invitations.incomingPage(recipient, home, null, 10).items().isEmpty());
        assertEquals(InvitationStatus.ACCEPTED, invitations.managed(manager, project).getFirst().status());
        assertTrue(directory.searchMembers(manager, project, "bob").members().isEmpty());
        assertTrue(directory.searchMembersForVerification(manager, project, "bob").members().isEmpty());
        assertThrows(ProjectAccessDeniedException.class, () -> access.requireAccess(guestContext, project, ProjectAction.VIEW));
        assertThrows(IllegalArgumentException.class, () -> invitations.accept(recipient, project, id));
        jdbc.update("UPDATE project_invitations SET expires_at=UTC_TIMESTAMP(6) + INTERVAL 1 HOUR WHERE id=?", id.toString());
        homeEnabled.set(false);
        assertTrue(directory.searchMembers(manager, project, "bob").members().isEmpty());
        assertThrows(ProjectAccessDeniedException.class, () -> access.requireAccess(guestContext, project, ProjectAction.VIEW));
        homeEnabled.set(true);
        invitations.revoke(manager, project, id);
        invitations.revoke(manager, project, id);
        assertThrows(ProjectAccessDeniedException.class, () -> directory.get(guestContext, project));
        assertThrows(ProjectAccessDeniedException.class, () -> directory.searchMembers(guestContext, project, "alice"));
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM project_invitation_history WHERE tenant_id=? AND project_id=? AND invitation_id=?", Integer.class, owner.value(), project.localId(), id.toString()));
        assertEquals(3, invitations.history(manager, project, id).size());
        assertTrue(invitations.incoming(recipient, home).isEmpty());
        assertThrows(ProjectAccessDeniedException.class, () -> access.requireAccess(guestContext, project, ProjectAction.VIEW));
        assertThrows(IllegalArgumentException.class, () -> invitations.accept(recipient, project, id));
    }
}
