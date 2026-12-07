package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcProjectInvitationService implements ProjectInvitationPort {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final ProjectAccessPort access;
    private final TenantRegistryPort registry;
    private final TenantMembershipPort memberships;
    private final TenantBoundaryGuard guard;
    public JdbcProjectInvitationService(DataSource source, ProjectAccessPort access, TenantRegistryPort registry, TenantMembershipPort memberships, TenantBoundaryGuard guard) {
        jdbc = new JdbcTemplate(Objects.requireNonNull(source)); tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        this.access = Objects.requireNonNull(access); this.registry = Objects.requireNonNull(registry);
        this.memberships = Objects.requireNonNull(memberships); this.guard = Objects.requireNonNull(guard);
    }
    @Override public ProjectInvitation invite(TrustedRequestContext manager, ProjectRef project, UUID id, SubjectRef target, TenantId home, Set<ProjectAction> permissions, Instant expiresAt) {
        Objects.requireNonNull(project); Objects.requireNonNull(id); Objects.requireNonNull(target); Objects.requireNonNull(home);
        var requested = Set.copyOf(Objects.requireNonNull(permissions));
        var expiry = Objects.requireNonNull(expiresAt).truncatedTo(ChronoUnit.MICROS);
        if (home.equals(project.tenantId()) || !target.active() || !requested.contains(ProjectAction.VIEW) || !expiry.isAfter(Instant.now())
                || target.issuer().length() > 255 || target.subject().length() > 255) throw new IllegalArgumentException("invalid invitation");
        access.requireAccess(manager, project, ProjectAction.MANAGE_PROJECT);
        return tx.execute(status -> {
            lockProject(project);
            access.requireAccess(manager, project, ProjectAction.MANAGE_PROJECT);
            if (!activeTenant(home) || !memberships.isAllowed(target, home)) throw new IllegalArgumentException("target membership unavailable");
            var existing = find(project, id, true);
            if (existing.isPresent()) {
                var value = existing.get();
                if (!value.creatorIssuer().equals(manager.subject().issuer()) || !value.creatorSubject().equals(manager.subject().subject())
                        || !value.invitation().targetIssuer().equals(target.issuer()) || !value.invitation().targetSubject().equals(target.subject())
                        || !value.invitation().homeTenant().equals(home) || !value.invitation().permissions().equals(requested) || !value.invitation().expiresAt().equals(expiry))
                    throw new ProjectInvitationConflictException();
                return value.invitation();
            }
            var count = jdbc.queryForObject("SELECT COUNT(*) FROM project_invitations WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY target_issuer=BINARY ? AND BINARY target_subject=BINARY ? AND status IN ('PENDING','ACCEPTED') AND expires_at>UTC_TIMESTAMP(6)",
                    Integer.class, project.tenantId().value(), project.localId(), target.issuer(), target.subject());
            if (count != null && count > 0) throw new ProjectInvitationConflictException();
            jdbc.update("INSERT INTO project_invitations VALUES (?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", project.tenantId().value(), project.localId(), id.toString(),
                    target.issuer(), target.subject(), home.value(), serialize(requested), LocalDateTime.ofInstant(expiry, ZoneOffset.UTC), InvitationStatus.PENDING.name(),
                    manager.subject().issuer(), manager.subject().subject());
            event(project, id, "CREATED", manager.subject());
            return new ProjectInvitation(project, id, target.issuer(), target.subject(), home, requested, expiry, InvitationStatus.PENDING);
        });
    }
    @Override public ProjectInvitation accept(TrustedRequestContext recipient, ProjectRef project, UUID id) {
        Objects.requireNonNull(project); Objects.requireNonNull(id);
        return tx.execute(status -> {
            var found = find(project, id, true).orElseThrow(() -> new TenantAccessDeniedException("invitation unavailable"));
            var invitation = found.invitation();
            if (recipient == null || !recipient.subject().issuer().equals(invitation.targetIssuer()) || !recipient.subject().subject().equals(invitation.targetSubject()))
                throw new TenantAccessDeniedException("invitation unavailable");
            requireHome(recipient, invitation.homeTenant());
            if (!found.live() || invitation.status() == InvitationStatus.REVOKED || !activeTenant(project.tenantId())) throw new IllegalArgumentException("invitation unavailable");
            if (invitation.status() == InvitationStatus.ACCEPTED) return invitation;
            int changed = jdbc.update("UPDATE project_invitations SET status='ACCEPTED' WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? AND status='PENDING' AND expires_at>UTC_TIMESTAMP(6)",
                    project.tenantId().value(), project.localId(), id.toString());
            if (changed != 1) throw new ProjectInvitationConflictException();
            event(project, id, "ACCEPTED", recipient.subject());
            return new ProjectInvitation(project, id, invitation.targetIssuer(), invitation.targetSubject(), invitation.homeTenant(), invitation.permissions(), invitation.expiresAt(), InvitationStatus.ACCEPTED);
        });
    }
    @Override public void revoke(TrustedRequestContext manager, ProjectRef project, UUID id) {
        access.requireAccess(manager, project, ProjectAction.MANAGE_PROJECT);
        tx.executeWithoutResult(status -> {
            lockProject(project); access.requireAccess(manager, project, ProjectAction.MANAGE_PROJECT);
            var invitation = find(project, id, true).orElseThrow(() -> new IllegalArgumentException("invitation unavailable")).invitation();
            if (invitation.status() == InvitationStatus.REVOKED) return;
            jdbc.update("UPDATE project_invitations SET status='REVOKED' WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                    project.tenantId().value(), project.localId(), id.toString());
            event(project, id, "REVOKED", manager.subject());
        });
    }
    @Override public List<ProjectInvitation> incoming(TrustedRequestContext recipient, TenantId home) {
        requireHome(recipient, home);
        var invitations = jdbc.query("SELECT tenant_id,project_id,id,target_issuer,target_subject,home_tenant,permissions,expires_at,status FROM project_invitations WHERE BINARY home_tenant=BINARY ? AND BINARY target_issuer=BINARY ? AND BINARY target_subject=BINARY ? AND status IN ('PENDING','ACCEPTED') AND expires_at>UTC_TIMESTAMP(6) ORDER BY created_at DESC LIMIT 100",
                (rs, n) -> new ProjectInvitation(new ProjectRef(new TenantId(rs.getString(1)), rs.getString(2)), UUID.fromString(rs.getString(3)), rs.getString(4), rs.getString(5),
                        new TenantId(rs.getString(6)), parse(rs.getString(7)), rs.getObject(8, LocalDateTime.class).toInstant(ZoneOffset.UTC), InvitationStatus.valueOf(rs.getString(9))),
                home.value(), recipient.subject().issuer(), recipient.subject().subject());
        requireHome(recipient, home);
        return invitations;
    }
    @Override public ProjectInvitationPage incomingPage(TrustedRequestContext recipient, TenantId home, ProjectInvitationCursor after, int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid invitation page size");
        requireHome(recipient, home);
        String owner = after == null ? null : after.ownerTenant();
        var rows = jdbc.query("SELECT tenant_id,project_id,id,target_issuer,target_subject,home_tenant,permissions,expires_at,status FROM project_invitations " +
                "WHERE BINARY home_tenant=BINARY ? AND BINARY target_issuer=BINARY ? AND BINARY target_subject=BINARY ? " +
                "AND status IN ('PENDING','ACCEPTED') AND expires_at>UTC_TIMESTAMP(6) AND (? IS NULL OR (BINARY tenant_id,BINARY project_id,BINARY id) > (BINARY ?,BINARY ?,BINARY ?)) " +
                "ORDER BY BINARY tenant_id,BINARY project_id,BINARY id LIMIT ?",
                (rs, n) -> new ProjectInvitation(new ProjectRef(new TenantId(rs.getString(1)), rs.getString(2)), UUID.fromString(rs.getString(3)), rs.getString(4), rs.getString(5),
                        new TenantId(rs.getString(6)), parse(rs.getString(7)), rs.getObject(8, LocalDateTime.class).toInstant(ZoneOffset.UTC), InvitationStatus.valueOf(rs.getString(9))),
                home.value(), recipient.subject().issuer(), recipient.subject().subject(), owner, owner,
                after == null ? null : after.projectId(), after == null ? null : after.id().toString(), limit + 1);
        var page = rows.stream().limit(limit).toList();
        requireHome(recipient, home);
        var last = page.isEmpty() ? null : page.getLast();
        return new ProjectInvitationPage(page, rows.size() > limit ? new ProjectInvitationCursor(last.project().tenantId().value(), last.project().localId(), last.id()) : null);
    }
    @Override public ProjectManagedInvitationPage managedPage(TrustedRequestContext manager,ProjectRef project,ProjectManagedInvitationCursor after,int limit) {
        if(limit<1||limit>100||(after!=null&&(after.id()==null||after.createdAt()==null||after.createdAt().getYear()<1000||after.createdAt().getYear()>9999||after.createdAt().getNano()%1000!=0)))throw new IllegalArgumentException("invalid invitation cursor");
        access.requireAccess(manager,project,ProjectAction.VIEW);access.requireAccess(manager,project,ProjectAction.MANAGE_PROJECT);
        record Row(ProjectInvitation invitation,LocalDateTime createdAt) {}
        var rows=jdbc.query("SELECT id,target_issuer,target_subject,home_tenant,permissions,expires_at,status,created_at FROM project_invitations WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND (? IS NULL OR created_at < ? OR (created_at = ? AND id < ?)) ORDER BY created_at DESC,id DESC LIMIT ?",(rs,n)->new Row(new ProjectInvitation(project,UUID.fromString(rs.getString(1)),rs.getString(2),rs.getString(3),new TenantId(rs.getString(4)),parse(rs.getString(5)),rs.getObject(6,LocalDateTime.class).toInstant(ZoneOffset.UTC),InvitationStatus.valueOf(rs.getString(7))),rs.getObject(8,LocalDateTime.class)),project.tenantId().value(),project.localId(),after==null?null:after.createdAt(),after==null?null:after.createdAt(),after==null?null:after.createdAt(),after==null?null:after.id().toString(),limit+1);
        access.requireAccess(manager,project,ProjectAction.VIEW);access.requireAccess(manager,project,ProjectAction.MANAGE_PROJECT);
        var selected=rows.subList(0,Math.min(limit,rows.size()));var last=selected.isEmpty()?null:selected.getLast();
        return new ProjectManagedInvitationPage(selected.stream().map(Row::invitation).toList(),rows.size()>limit?new ProjectManagedInvitationCursor(last.createdAt(),last.invitation().id()):null);
    }
    @Override public List<ProjectInvitation> managed(TrustedRequestContext manager, ProjectRef project) {
        access.requireAccess(manager, project, ProjectAction.MANAGE_PROJECT);
        return jdbc.query("SELECT id,target_issuer,target_subject,home_tenant,permissions,expires_at,status FROM project_invitations WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? ORDER BY created_at DESC LIMIT 100",
                (rs, n) -> new ProjectInvitation(project, UUID.fromString(rs.getString(1)), rs.getString(2), rs.getString(3), new TenantId(rs.getString(4)),
                        parse(rs.getString(5)), rs.getObject(6, LocalDateTime.class).toInstant(ZoneOffset.UTC), InvitationStatus.valueOf(rs.getString(7))),
                project.tenantId().value(), project.localId());
    }
    @Override public List<ProjectInvitationEvent> history(TrustedRequestContext manager, ProjectRef project, UUID id) {
        access.requireAccess(manager, project, ProjectAction.MANAGE_PROJECT);
        return jdbc.query("SELECT event_type,actor_issuer,actor_subject,occurred_at FROM project_invitation_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND invitation_id=? ORDER BY event_id",
                (rs, n) -> new ProjectInvitationEvent(rs.getString(1), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDateTime.class).toInstant(ZoneOffset.UTC)),
                project.tenantId().value(), project.localId(), id.toString());
    }
    private record Stored(ProjectInvitation invitation, String creatorIssuer, String creatorSubject, boolean live) {}
    private Optional<Stored> find(ProjectRef project, UUID id, boolean lock) {
        return jdbc.query("SELECT target_issuer,target_subject,home_tenant,permissions,expires_at,status,creator_issuer,creator_subject,expires_at>UTC_TIMESTAMP(6) FROM project_invitations WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?" + (lock ? " FOR UPDATE" : ""),
                (rs, n) -> new Stored(new ProjectInvitation(project, id, rs.getString(1), rs.getString(2), new TenantId(rs.getString(3)), parse(rs.getString(4)),
                        rs.getObject(5, LocalDateTime.class).toInstant(ZoneOffset.UTC), InvitationStatus.valueOf(rs.getString(6))), rs.getString(7), rs.getString(8), rs.getBoolean(9)),
                project.tenantId().value(), project.localId(), id.toString()).stream().findFirst();
    }
    private void lockProject(ProjectRef project) {
        if (jdbc.query("SELECT project_id FROM project_catalog WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? FOR UPDATE", (rs, n) -> rs.getString(1), project.tenantId().value(), project.localId()).isEmpty())
            throw new IllegalArgumentException("project unavailable");
    }
    private void event(ProjectRef project, UUID id, String kind, SubjectRef actor) {
        jdbc.update("INSERT INTO project_invitation_history (tenant_id,project_id,invitation_id,event_type,actor_issuer,actor_subject,occurred_at) VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                project.tenantId().value(), project.localId(), id.toString(), kind, actor.issuer(), actor.subject());
    }
    private void requireHome(TrustedRequestContext context, TenantId home) {
        guard.requireTenant(context, home);
        if (!activeTenant(home) || !memberships.isAllowed(context.subject(), home)) throw new TenantAccessDeniedException("home tenant unavailable");
    }
    private boolean activeTenant(TenantId tenant) { return registry.findById(tenant).filter(value -> value.id().equals(tenant) && value.status() == TenantStatus.ACTIVE).isPresent(); }
    private static String serialize(Set<ProjectAction> actions) { return actions.stream().map(Enum::name).sorted().collect(Collectors.joining(",")); }
    private static Set<ProjectAction> parse(String value) { return Arrays.stream(value.split(",")).map(ProjectAction::valueOf).collect(Collectors.toUnmodifiableSet()); }
}
