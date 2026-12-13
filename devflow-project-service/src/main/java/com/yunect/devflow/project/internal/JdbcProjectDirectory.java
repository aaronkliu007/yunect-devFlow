package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.util.*;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcProjectDirectory implements ProjectDirectoryPort {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final ProjectAccessPort access;
    private final ProjectSubjectEligibilityPort eligibility;
    private final TenantRegistryPort registry;
    private final TenantMembershipPort memberships;
    private final TenantAdministrationPort admins;
    private final TenantBoundaryGuard guard;
    public JdbcProjectDirectory(DataSource dataSource, ProjectAccessPort access, TenantRegistryPort registry,
            TenantMembershipPort memberships, TenantAdministrationPort admins, TenantBoundaryGuard guard, ProjectSubjectEligibilityPort eligibility) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(dataSource));
        this.tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        this.access = Objects.requireNonNull(access); this.registry = Objects.requireNonNull(registry);
        this.memberships = Objects.requireNonNull(memberships); this.admins = Objects.requireNonNull(admins); this.guard = Objects.requireNonNull(guard);
        this.eligibility = Objects.requireNonNull(eligibility);
    }
    @Override public ProjectSummary create(TrustedRequestContext context, ProjectRef project, String name) {
        Objects.requireNonNull(project); admins.requireAdministrator(context, project.tenantId());
        if (!project.localId().matches("[a-z0-9][a-z0-9_-]{0,127}") || name == null || name.strip().isEmpty() || name.strip().length() > 160)
            throw new IllegalArgumentException("invalid project identifier or name");
        String title = name.strip();
        try {
            return tx.execute(status -> {
                admins.requireAdministrator(context, project.tenantId());
                jdbc.update("INSERT INTO project_catalog VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))", project.tenantId().value(), project.localId(), title,
                        context.subject().issuer(), context.subject().subject());
                for (var action : Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM, ProjectAction.VERIFY_DEFECT,
                        ProjectAction.EDIT_REQUIREMENT, ProjectAction.MANAGE_TEST_CASES, ProjectAction.EXECUTE_TESTS, ProjectAction.MANAGE_PROJECT, ProjectAction.LOG_TIME, ProjectAction.VIEW_PROJECT_TIME, ProjectAction.MANAGE_PROJECT_TIME, ProjectAction.VIEW_PROJECT_BASELINE, ProjectAction.MANAGE_PROJECT_BASELINE)) jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",
                        project.tenantId().value(), project.localId(), context.subject().issuer(), context.subject().subject(), action.name());
                return new ProjectSummary(project, title);
            });
        } catch (DuplicateKeyException duplicate) {
            var same = jdbc.query("SELECT name,creator_issuer,creator_subject FROM project_catalog WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",
                    (rs, n) -> title.equals(rs.getString(1)) && context.subject().issuer().equals(rs.getString(2)) && context.subject().subject().equals(rs.getString(3)),
                    project.tenantId().value(), project.localId());
            if (same.size() != 1 || !same.getFirst()) throw new ProjectConflictException();
            return new ProjectSummary(project, title);
        }
    }
    @Override public ProjectSummary get(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows = jdbc.query("SELECT name FROM project_catalog WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",
                (rs, n) -> new ProjectSummary(project, rs.getString(1)), project.tenantId().value(), project.localId());
        access.requireAccess(context, project, ProjectAction.VIEW);
        if (rows.size() != 1) throw new ProjectAccessDeniedException("project unavailable");
        return rows.getFirst();
    }
    @Override public void requireVisibleAll(TrustedRequestContext context,List<ProjectRef> projects) {
        Objects.requireNonNull(projects);
        if(projects.size()<2 || projects.size()>100 || projects.stream().anyMatch(Objects::isNull)
                || projects.stream().anyMatch(p->!p.tenantId().equals(projects.getFirst().tenantId()))) {
            ProjectDirectoryPort.super.requireVisibleAll(context,projects);return;
        }
        access.requireAccessAll(context,projects,ProjectAction.VIEW);
        var ids=projects.stream().map(ProjectRef::localId).collect(Collectors.toSet());
        var args=new ArrayList<Object>();args.add(projects.getFirst().tenantId().value());args.addAll(ids);
        var placeholders=String.join(",",Collections.nCopies(ids.size(),"?"));
        var found=new HashSet<>(jdbc.queryForList("SELECT project_id FROM project_catalog WHERE BINARY tenant_id=BINARY ? AND BINARY project_id IN ("+placeholders+")",String.class,args.toArray()));
        access.requireAccessAll(context,projects,ProjectAction.VIEW);
        if(!found.equals(ids))throw new ProjectAccessDeniedException("project unavailable");
    }
    @Override public List<ProjectSummary> list(TrustedRequestContext context, TenantId tenant) {
        requireTenant(context, tenant);
        var projects = jdbc.query("SELECT p.project_id,p.name FROM project_catalog p WHERE BINARY p.tenant_id=BINARY ? AND EXISTS (SELECT 1 FROM project_grants g WHERE BINARY g.tenant_id=BINARY p.tenant_id AND BINARY g.project_id=BINARY p.project_id AND BINARY g.issuer=BINARY ? AND BINARY g.subject_id=BINARY ? AND g.action='VIEW') ORDER BY p.name,p.project_id LIMIT 100",
                (rs, n) -> new ProjectSummary(new ProjectRef(tenant, rs.getString(1)), rs.getString(2)),
                tenant.value(), context.subject().issuer(), context.subject().subject());
        access.requireAccessAll(context, projects.stream().map(ProjectSummary::project).toList(), ProjectAction.VIEW);
        return projects;
    }
    @Override public ProjectPage listPage(TrustedRequestContext context, TenantId tenant, String after, int limit) {
        if (limit < 1 || limit > 100 || (after != null && !after.matches("[a-z0-9][a-z0-9_-]{0,127}")))
            throw new IllegalArgumentException("invalid project page request");
        requireTenant(context, tenant);
        var projects = jdbc.query("SELECT p.project_id,p.name FROM project_catalog p WHERE BINARY p.tenant_id=BINARY ? " +
                "AND (? IS NULL OR BINARY p.project_id > BINARY ?) AND EXISTS (SELECT 1 FROM project_grants g " +
                "WHERE BINARY g.tenant_id=BINARY p.tenant_id AND BINARY g.project_id=BINARY p.project_id " +
                "AND BINARY g.issuer=BINARY ? AND BINARY g.subject_id=BINARY ? AND g.action='VIEW') " +
                "ORDER BY BINARY p.project_id LIMIT ?",
                (rs, n) -> new ProjectSummary(new ProjectRef(tenant, rs.getString(1)), rs.getString(2)),
                tenant.value(), after, after, context.subject().issuer(), context.subject().subject(), limit + 1);
        var page = projects.stream().limit(limit).toList();
        access.requireAccessAll(context, page.stream().map(ProjectSummary::project).toList(), ProjectAction.VIEW);
        requireTenant(context, tenant);
        return new ProjectPage(page, projects.size() > limit ? page.getLast().project().localId() : null);
    }
    @Override public ProjectMemberPermissions memberPermissions(TrustedRequestContext context, ProjectRef project, SubjectRef target) {
        Objects.requireNonNull(target);
        access.requireAccess(context, project, ProjectAction.MANAGE_PROJECT);
        return tx.execute(status -> {
            lockProject(project);
            access.requireAccess(context, project, ProjectAction.MANAGE_PROJECT);
            return readPermissions(project, target);
        });
    }
    @Override public ProjectMemberChoices searchMembers(TrustedRequestContext context, ProjectRef project, String query) {
        return searchMembers(context, project, query, null);
    }
    @Override public ProjectVisibleSubjectPage visibleSubjects(TrustedRequestContext context,ProjectRef project,String issuer,String after,int limit) {
        if(issuer==null||issuer.isBlank()||issuer.length()>255||limit<1||limit>100||after!=null&&(after.isBlank()||after.length()>255))throw new IllegalArgumentException("invalid subject page");
        access.requireAccess(context,project,ProjectAction.VIEW);
        var sql="SELECT subject_id FROM (SELECT subject_id COLLATE utf8mb4_0900_bin AS subject_id FROM project_grants WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY issuer=BINARY ? AND action='VIEW' UNION SELECT target_subject COLLATE utf8mb4_0900_bin FROM project_invitations WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY target_issuer=BINARY ? AND status='ACCEPTED' AND expires_at>UTC_TIMESTAMP(6)) candidates WHERE (? IS NULL OR BINARY subject_id>BINARY ?) ORDER BY BINARY subject_id LIMIT ?";
        var rows=jdbc.query(sql,(rs,n)->rs.getString(1),project.tenantId().value(),project.localId(),issuer,project.tenantId().value(),project.localId(),issuer,after,after,limit+1);
        var scanned=rows.subList(0,Math.min(limit,rows.size()));var visible=scanned.stream().filter(subject->eligibility.canView(new SubjectRef(issuer,subject,true),project)).toList();
        access.requireAccess(context,project,ProjectAction.VIEW);return new ProjectVisibleSubjectPage(visible,rows.size()>limit?scanned.getLast():null);
    }
    @Override public ProjectGrantedMemberPage grantedMembers(TrustedRequestContext context,ProjectRef project,ProjectMemberCursor after,int limit) {
        access.requireAccess(context,project,ProjectAction.VIEW);access.requireAccess(context,project,ProjectAction.MANAGE_PROJECT);
        if(limit<1||limit>50||(after!=null&&(after.issuer()==null||after.issuer().isBlank()||after.issuer().length()>255||after.subject()==null||after.subject().isBlank()||after.subject().length()>255)))throw new IllegalArgumentException("invalid member cursor");
        var ids=jdbc.query("SELECT issuer,subject_id FROM project_grants WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND action='VIEW' AND (? IS NULL OR BINARY issuer>BINARY ? OR (BINARY issuer=BINARY ? AND BINARY subject_id>BINARY ?)) ORDER BY BINARY issuer,BINARY subject_id LIMIT ?",(rs,n)->new ProjectMemberCursor(rs.getString(1),rs.getString(2)),project.tenantId().value(),project.localId(),after==null?null:after.issuer(),after==null?null:after.issuer(),after==null?null:after.issuer(),after==null?null:after.subject(),limit+1);
        var selected=ids.subList(0,Math.min(limit,ids.size()));var results=new ArrayList<ProjectGrantedMember>();
        for(var id:selected){var target=new SubjectRef(id.issuer(),id.subject(),true);var permissions=readPermissions(project,target);if(permissions.permissions().contains(ProjectAction.VIEW))results.add(new ProjectGrantedMember(id.issuer(),id.subject(),permissions.permissions(),permissions.revision(),memberships.isAllowed(target,project.tenantId())));}
        access.requireAccess(context,project,ProjectAction.VIEW);access.requireAccess(context,project,ProjectAction.MANAGE_PROJECT);
        return new ProjectGrantedMemberPage(results,ids.size()>limit?selected.getLast():null);
    }
    @Override public ProjectMemberChoices searchMembersForVerification(TrustedRequestContext context, ProjectRef project, String query) {
        return searchMembers(context, project, query, ProjectAction.VERIFY_DEFECT);
    }
    @Override public ProjectMemberChoices searchMembersForRequirementAcceptance(TrustedRequestContext context, ProjectRef project, String query) { return searchMembers(context, project, query, ProjectAction.EDIT_REQUIREMENT); }
    @Override public ProjectMemberChoices searchMembersForWorkItemReturn(TrustedRequestContext context, ProjectRef project, String query) { return searchMembers(context, project, query, ProjectAction.UPDATE_WORK_ITEM); }
    @Override public ProjectMemberChoices searchMembersForTesting(TrustedRequestContext context, ProjectRef project, String query) { return searchMembers(context, project, query, ProjectAction.EXECUTE_TESTS); }
    private ProjectMemberChoices searchMembers(TrustedRequestContext context, ProjectRef project, String query, ProjectAction purpose) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        String text = query == null ? "" : query.strip();
        if (text.length() > 120) throw new IllegalArgumentException("query too long");
        String pattern = "%" + text.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        String sql = "SELECT issuer,subject_id FROM (" +
                "SELECT issuer COLLATE utf8mb4_0900_bin AS issuer,subject_id COLLATE utf8mb4_0900_bin AS subject_id FROM project_grants WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND action='VIEW' " +
                "UNION SELECT target_issuer COLLATE utf8mb4_0900_bin,target_subject COLLATE utf8mb4_0900_bin FROM project_invitations WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND status='ACCEPTED' AND expires_at>UTC_TIMESTAMP(6)" +
                ") candidates WHERE subject_id LIKE ? ESCAPE '!' OR issuer LIKE ? ESCAPE '!' ORDER BY subject_id,issuer LIMIT 101";
        var candidates = jdbc.query(sql, (rs,n) -> new ProjectMemberChoice(rs.getString(1), rs.getString(2)), project.tenantId().value(), project.localId(), project.tenantId().value(), project.localId(), pattern, pattern);
        var choices = candidates.stream().limit(100).filter(value -> {
            var target = new SubjectRef(value.issuer(), value.subject(), true);
            return purpose != null ? eligibility.canPerform(target, project, purpose) : eligibility.canView(target, project);
        }).toList();
        access.requireAccess(context, project, ProjectAction.VIEW);
        return new ProjectMemberChoices(choices.stream().limit(20).toList(), candidates.size() > 100 || choices.size() > 20);
    }
    @Override public ProjectMemberPermissions replacePermissions(TrustedRequestContext context, ProjectRef project, SubjectRef target, Set<ProjectAction> permissions, long expectedRevision) {
        Objects.requireNonNull(target); var requested = Set.copyOf(Objects.requireNonNull(permissions));
        if (expectedRevision < 0 || target.issuer().length() > 255 || target.subject().length() > 255 || (!requested.isEmpty() && !requested.contains(ProjectAction.VIEW)))
            throw new IllegalArgumentException("invalid target or permissions");
        if (context.subject().issuer().equals(target.issuer()) && context.subject().subject().equals(target.subject()) && !requested.contains(ProjectAction.MANAGE_PROJECT))
            throw new IllegalArgumentException("cannot remove own project management permission");
        access.requireAccess(context, project, ProjectAction.MANAGE_PROJECT);
        return tx.execute(status -> {
            lockProject(project);
            access.requireAccess(context, project, ProjectAction.MANAGE_PROJECT);
            if (!requested.isEmpty() && !memberships.isAllowed(target, project.tenantId())) throw new IllegalArgumentException("target is not an active tenant member");
            var previous = readPermissions(project, target);
            if (previous.revision() != expectedRevision) throw new ProjectPermissionsConflictException();
            if (previous.permissions().equals(requested)) return previous;
            long revision = Math.addExact(expectedRevision, 1);
            jdbc.update("DELETE FROM project_grants WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ?",
                    project.tenantId().value(), project.localId(), target.issuer(), target.subject());
            for (var action : requested) jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", project.tenantId().value(), project.localId(), target.issuer(), target.subject(), action.name());
            jdbc.update("INSERT INTO project_member_versions VALUES (?,?,?,?,?) ON DUPLICATE KEY UPDATE revision=VALUES(revision)",
                    project.tenantId().value(), project.localId(), target.issuer(), target.subject(), revision);
            jdbc.update("INSERT INTO project_permission_history (tenant_id,project_id,actor_issuer,actor_subject,target_issuer,target_subject,previous_permissions,permissions,revision,occurred_at) VALUES (?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                    project.tenantId().value(), project.localId(), context.subject().issuer(), context.subject().subject(), target.issuer(), target.subject(),
                    serialize(previous.permissions()), serialize(requested), revision);
            return new ProjectMemberPermissions(target.issuer(), target.subject(), requested, revision);
        });
    }
    @Override public List<ProjectPermissionChange> history(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.MANAGE_PROJECT);
        return jdbc.query("SELECT actor_issuer,actor_subject,target_issuer,target_subject,previous_permissions,permissions,revision,occurred_at FROM project_permission_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? ORDER BY event_id DESC LIMIT 100",
                (rs, n) -> new ProjectPermissionChange(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), parsePermissions(rs.getString(5)), parsePermissions(rs.getString(6)), rs.getLong(7),
                        rs.getTimestamp(8, Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant()), project.tenantId().value(), project.localId());
    }
    private void lockProject(ProjectRef project) {
        var locked = jdbc.query("SELECT project_id FROM project_catalog WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? FOR UPDATE",
                (rs, n) -> rs.getString(1), project.tenantId().value(), project.localId());
        if (locked.isEmpty()) throw new IllegalArgumentException("project unavailable");
    }
    private ProjectMemberPermissions readPermissions(ProjectRef project, SubjectRef target) {
        var actions = Set.copyOf(jdbc.query("SELECT action FROM project_grants WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ?",
                (rs, n) -> ProjectAction.valueOf(rs.getString(1)), project.tenantId().value(), project.localId(), target.issuer(), target.subject()));
        var versions = jdbc.query("SELECT revision FROM project_member_versions WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ?",
                (rs, n) -> rs.getLong(1), project.tenantId().value(), project.localId(), target.issuer(), target.subject());
        return new ProjectMemberPermissions(target.issuer(), target.subject(), actions, versions.isEmpty() ? 0 : versions.getFirst());
    }
    private String serialize(Set<ProjectAction> actions) { return actions.stream().map(Enum::name).sorted().collect(Collectors.joining(",")); }
    private Set<ProjectAction> parsePermissions(String value) {
        if (value.isEmpty()) return Set.of();
        return Arrays.stream(value.split(",")).map(ProjectAction::valueOf).collect(Collectors.toUnmodifiableSet());
    }
    private void requireTenant(TrustedRequestContext context, TenantId tenant) {
        guard.requireTenant(context, tenant);
        var record = registry.findById(tenant).orElseThrow(() -> new TenantAccessDeniedException("tenant unavailable"));
        if (!tenant.equals(record.id()) || record.status() != TenantStatus.ACTIVE || !memberships.isAllowed(context.subject(), tenant))
            throw new TenantAccessDeniedException("tenant unavailable");
    }
}
