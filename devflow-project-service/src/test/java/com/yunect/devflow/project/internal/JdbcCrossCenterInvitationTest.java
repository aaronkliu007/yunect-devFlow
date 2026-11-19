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
        var invite = invitations.invite(manager, project, id, bob, home, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM), expiry);
        assertEquals(InvitationStatus.PENDING, invite.status());
        assertEquals(1, invitations.managed(manager, project).size());
        assertEquals(invite, invitations.invite(manager, project, id, bob, home, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM), expiry));
        assertThrows(ProjectInvitationConflictException.class, () -> invitations.invite(manager, project, UUID.randomUUID(), bob, home, Set.of(ProjectAction.VIEW), expiry));
        assertFalse(guests.allows(bob, project, ProjectAction.VIEW));
        assertEquals(1, invitations.incoming(recipient, home).size());
        var wrong = new TrustedRequestContext(new SubjectRef("issuer", "mallory", true), home, "wrong");
        assertThrows(TenantAccessDeniedException.class, () -> invitations.accept(wrong, project, id));
        assertEquals(InvitationStatus.ACCEPTED, invitations.accept(recipient, project, id).status());
        assertEquals("bob", directory.searchMembers(manager, project, "bob").members().getFirst().subject());
        assertEquals(InvitationStatus.ACCEPTED, invitations.accept(recipient, project, id).status());
        var guestContext = new TrustedRequestContext(bob, owner, "guest");
        assertDoesNotThrow(() -> access.requireAccess(guestContext, project, ProjectAction.VIEW));
        assertEquals("alice", directory.searchMembers(guestContext, project, "alice").members().getFirst().subject());
        assertDoesNotThrow(() -> access.requireAccess(guestContext, project, ProjectAction.CREATE_WORK_ITEM));
        assertThrows(ProjectAccessDeniedException.class, () -> access.requireAccess(guestContext, project, ProjectAction.MANAGE_PROJECT));
        assertThrows(ProjectAccessDeniedException.class, () -> access.requireAccess(guestContext, new ProjectRef(owner, "other"), ProjectAction.VIEW));
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(ds);
        jdbc.update("UPDATE project_invitations SET expires_at=UTC_TIMESTAMP(6) - INTERVAL 1 SECOND WHERE id=?", id.toString());
        assertTrue(directory.searchMembers(manager, project, "bob").members().isEmpty());
        assertThrows(ProjectAccessDeniedException.class, () -> access.requireAccess(guestContext, project, ProjectAction.VIEW));
        assertThrows(IllegalArgumentException.class, () -> invitations.accept(recipient, project, id));
        jdbc.update("UPDATE project_invitations SET expires_at=UTC_TIMESTAMP(6) + INTERVAL 1 HOUR WHERE id=?", id.toString());
        homeEnabled.set(false);
        assertTrue(directory.searchMembers(manager, project, "bob").members().isEmpty());
        assertThrows(ProjectAccessDeniedException.class, () -> access.requireAccess(guestContext, project, ProjectAction.VIEW));
        homeEnabled.set(true);
        invitations.revoke(manager, project, id);
        invitations.revoke(manager, project, id);
        assertThrows(ProjectAccessDeniedException.class, () -> directory.searchMembers(guestContext, project, "alice"));
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM project_invitation_history WHERE invitation_id=?", Integer.class, id.toString()));
        assertEquals(3, invitations.history(manager, project, id).size());
        assertTrue(invitations.incoming(recipient, home).isEmpty());
        assertThrows(ProjectAccessDeniedException.class, () -> access.requireAccess(guestContext, project, ProjectAction.VIEW));
        assertThrows(IllegalArgumentException.class, () -> invitations.accept(recipient, project, id));
    }
}
