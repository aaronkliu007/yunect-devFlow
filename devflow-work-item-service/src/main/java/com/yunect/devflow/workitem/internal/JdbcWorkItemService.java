package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.workitem.api.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcWorkItemService implements IdempotentWorkItemCommandService, InitialWorkItemCreationService, WorkItemQueryService, WorkItemStatusService, WorkItemAssignmentService, WorkItemRequirementLinkService, WorkItemDetailsService, WorkItemPlanService, WorkItemCommentService {
    private final JdbcTemplate jdbc;
    private final ProjectAccessPort access;
    private final ProjectSubjectEligibilityPort eligibility;
    private final RequirementReferenceVerifier requirements;
    private final TransactionTemplate transactions;
    public JdbcWorkItemService(DataSource dataSource, ProjectAccessPort access) {
        this(dataSource, access, (subject, project) -> false);
    }
    public JdbcWorkItemService(DataSource dataSource, ProjectAccessPort access, ProjectSubjectEligibilityPort eligibility) {
        this(dataSource, access, eligibility, (actor, project, id, version) -> { throw new IllegalArgumentException("requirement module unavailable"); });
    }
    public JdbcWorkItemService(DataSource dataSource, ProjectAccessPort access, ProjectSubjectEligibilityPort eligibility, RequirementReferenceVerifier requirements) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(dataSource));
        this.access = Objects.requireNonNull(access);
        this.eligibility = Objects.requireNonNull(eligibility);
        this.requirements = Objects.requireNonNull(requirements);
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }
    @Override public WorkItemView create(TrustedRequestContext context, CreateWorkItemCommand command) {
        return create(context, new WorkItemId(UUID.randomUUID()), command);
    }
    @Override public WorkItemView createWithInitialPlan(TrustedRequestContext context, WorkItemId id, InitialWorkItemPlan initial) {
        Objects.requireNonNull(context); Objects.requireNonNull(id); Objects.requireNonNull(initial);
        var command = initial.command(); var project = command.project(); var assignee = initial.assignee();
        access.requireAccess(context, project, ProjectAction.CREATE_WORK_ITEM);
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        if (command.title().length() > 255 || command.title().getBytes(StandardCharsets.UTF_8).length > 1020) throw new IllegalArgumentException("title too long");
        // A previous attempt may already have committed before this eligibility check.
        if (assignee != null && !eligibility.canView(assignee, project)) throw new WorkItemAssigneeUnavailableException();
        String tenant = project.tenantId().value(), projectId = project.localId(), itemId = id.value().toString();
        String issuer = assignee == null ? null : assignee.issuer(), subject = assignee == null ? null : assignee.subject();
        try {
            transactions.executeWithoutResult(tx -> {
                access.requireAccess(context, project, ProjectAction.CREATE_WORK_ITEM);
                access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
                if (assignee != null && !eligibility.canView(assignee, project)) throw new WorkItemAssigneeUnavailableException();
                jdbc.update("INSERT INTO work_items (id,tenant_id,project_id,title,original_title,creator_issuer,creator_subject,item_type,assignee_issuer,assignee_subject,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", itemId, tenant, projectId, command.title(), command.title(), context.subject().issuer(), context.subject().subject(), command.type().name(), issuer, subject);
                jdbc.update("INSERT INTO work_item_initial_plans (item_id,tenant_id,project_id,actor_issuer,actor_subject,assignee_issuer,assignee_subject,start_date,due_date,source_requirement,source_version) VALUES (?,?,?,?,?,?,?,?,?,?,?)", itemId, tenant, projectId, context.subject().issuer(), context.subject().subject(), issuer, subject, initial.startDate(), initial.dueDate(), initial.sourceRequirement().toString(), initial.sourceVersion());
                if (assignee != null) jdbc.update("INSERT INTO work_item_assignment_history VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", tenant, projectId, itemId, 1, null, null, issuer, subject, context.subject().issuer(), context.subject().subject());
                if (initial.startDate() != null || initial.dueDate() != null) {
                    jdbc.update("INSERT INTO work_item_plans VALUES (?,?,?,?,?,?)", tenant, projectId, itemId, WorkItemPriority.NORMAL.name(), initial.startDate(), initial.dueDate());
                    jdbc.update("INSERT INTO work_item_plan_history VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", tenant, projectId, itemId, 1, command.title(), WorkItemPriority.NORMAL.name(), null, null, command.title(), WorkItemPriority.NORMAL.name(), initial.startDate(), initial.dueDate(), context.subject().issuer(), context.subject().subject());
                }
            });
        } catch (DuplicateKeyException duplicate) {
            var matches = jdbc.query("SELECT p.tenant_id,p.project_id,p.actor_issuer,p.actor_subject,p.assignee_issuer,p.assignee_subject,p.start_date,p.due_date,w.original_title,w.item_type,p.source_requirement,p.source_version FROM work_item_initial_plans p JOIN work_items w ON w.id=p.item_id WHERE p.item_id=?", (rs,n) -> tenant.equals(rs.getString(1)) && projectId.equals(rs.getString(2)) && context.subject().issuer().equals(rs.getString(3)) && context.subject().subject().equals(rs.getString(4)) && Objects.equals(issuer,rs.getString(5)) && Objects.equals(subject,rs.getString(6)) && Objects.equals(initial.startDate(),rs.getObject(7,java.time.LocalDate.class)) && Objects.equals(initial.dueDate(),rs.getObject(8,java.time.LocalDate.class)) && command.title().equals(rs.getString(9)) && command.type().name().equals(rs.getString(10)) && initial.sourceRequirement().toString().equals(rs.getString(11)) && Objects.equals(initial.sourceVersion(),rs.getObject(12,Long.class)), itemId);
            if (matches.size() != 1 || !matches.getFirst()) throw new WorkItemConflictException();
        }
        return get(context, project, id);
    }
    @Override public WorkItemView create(TrustedRequestContext context, WorkItemId id, CreateWorkItemCommand command) {
        Objects.requireNonNull(id); Objects.requireNonNull(command);
        access.requireAccess(context, command.project(), ProjectAction.CREATE_WORK_ITEM);
        if (command.title().length() > 255 || command.title().getBytes(StandardCharsets.UTF_8).length > 1020)
            throw new IllegalArgumentException("title too long");
        try {
            jdbc.update("INSERT INTO work_items (id,tenant_id,project_id,title,original_title,creator_issuer,creator_subject,item_type,created_at) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", id.value().toString(), command.project().tenantId().value(),
                    command.project().localId(), command.title(), command.title(), context.subject().issuer(), context.subject().subject(), command.type().name());
        } catch (DuplicateKeyException duplicate) {
            record Existing(boolean same, String currentTitle, WorkItemStatus status, long version, String issuer, String subject, WorkItemType type) {}
            var same = jdbc.query("SELECT tenant_id,project_id,title,creator_issuer,creator_subject,status,version,assignee_issuer,assignee_subject,item_type,original_title FROM work_items WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND NOT EXISTS (SELECT 1 FROM work_item_initial_plans p WHERE p.item_id=work_items.id)", (rs, n) -> new Existing(
                    command.project().tenantId().value().equals(rs.getString(1)) && command.project().localId().equals(rs.getString(2))
                    && command.title().equals(rs.getString(11)) && context.subject().issuer().equals(rs.getString(4))
                    && context.subject().subject().equals(rs.getString(5)) && command.type().name().equals(rs.getString(10)), rs.getString(3), WorkItemStatus.valueOf(rs.getString(6)), rs.getLong(7), rs.getString(8), rs.getString(9), WorkItemType.valueOf(rs.getString(10))), id.value().toString(), command.project().tenantId().value(), command.project().localId());
            if (same.size() != 1 || !same.getFirst().same()) throw new WorkItemConflictException();
            return new WorkItemView(id, command.project(), same.getFirst().currentTitle(), same.getFirst().status(), same.getFirst().version(), same.getFirst().issuer(), same.getFirst().subject(), same.getFirst().type());
        }
        return new WorkItemView(id, command.project(), command.title(), WorkItemStatus.TODO, 1, null, null, command.type());
    }
    @Override public List<WorkItemView> list(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT id,title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? ORDER BY created_at DESC,id DESC LIMIT 100",
                (rs, n) -> new WorkItemView(new WorkItemId(UUID.fromString(rs.getString(1))), project, rs.getString(2), WorkItemStatus.valueOf(rs.getString(3)), rs.getLong(4), rs.getString(5), rs.getString(6), WorkItemType.valueOf(rs.getString(7))), project.tenantId().value(), project.localId());
    }
    @Override public List<WorkItemStatusCount> statusSummary(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT item_type,status,COUNT(*) FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? GROUP BY item_type,status",
                (rs,n) -> new WorkItemStatusCount(WorkItemType.valueOf(rs.getString(1)),WorkItemStatus.valueOf(rs.getString(2)),rs.getLong(3)), project.tenantId().value(),project.localId());
    }
    @Override public WorkItemPage workItemPage(TrustedRequestContext context, ProjectRef project, WorkItemType type, UUID before, int limit) {
        return searchWorkItems(context, project, new WorkItemFilter(type, null, null, null, null), before, limit);
    }
    @Override public WorkItemPage searchWorkItems(TrustedRequestContext context, ProjectRef project, WorkItemFilter criteria, UUID before, int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        access.requireAccess(context, project, ProjectAction.VIEW);
        Objects.requireNonNull(criteria);
        String tenant = project.tenantId().value(), projectId = project.localId();
        var args = new java.util.ArrayList<Object>(); args.add(tenant); args.add(projectId);
        var filter = new StringBuilder();
        if (criteria.type() != null) { filter.append(" AND item_type=?"); args.add(criteria.type().name()); }
        if (criteria.status() != null) { filter.append(" AND status=?"); args.add(criteria.status().name()); }
        if (criteria.assigneeIssuer() != null) { filter.append(" AND BINARY assignee_issuer=BINARY ? AND BINARY assignee_subject=BINARY ?"); args.add(criteria.assigneeIssuer()); args.add(criteria.assigneeSubject()); }
        if (criteria.keyword() != null) { filter.append(" AND title LIKE ? ESCAPE '!'"); args.add("%" + criteria.keyword().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%"); }
        if (criteria.iterationId() != null) { filter.append(" AND EXISTS (SELECT 1 FROM work_item_iteration_heads iter WHERE iter.tenant_id=work_items.tenant_id AND iter.project_id=work_items.project_id AND iter.item_id=work_items.id AND iter.target_id=?)"); args.add(criteria.iterationId().toString()); }
        if (before != null) {
            var anchorArgs = new java.util.ArrayList<Object>(args); anchorArgs.add(before.toString());
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?" + filter + " AND id=?", Integer.class, anchorArgs.toArray());
            if (count == null || count != 1) throw new IllegalArgumentException("invalid cursor");
        }
        String position = "";
        if (before != null) {
            position = " AND (created_at,id) < (SELECT created_at,id FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?)";
            args.add(tenant); args.add(projectId); args.add(before.toString());
        }
        args.add(limit + 1);
        var rows = jdbc.query("SELECT id,title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?" + filter + position + " ORDER BY created_at DESC,id DESC LIMIT ?",
                (rs,n) -> new WorkItemView(new WorkItemId(UUID.fromString(rs.getString(1))), project, rs.getString(2), WorkItemStatus.valueOf(rs.getString(3)), rs.getLong(4), rs.getString(5), rs.getString(6), WorkItemType.valueOf(rs.getString(7))), args.toArray());
        var selected = rows.subList(0, Math.min(limit, rows.size()));
        return new WorkItemPage(selected, rows.size() > limit ? selected.getLast().id().value() : null);
    }
    @Override public WorkItemPage unfinishedPersonalWork(TrustedRequestContext context, ProjectRef project, UUID before, int limit) {
        var result=unfinishedPersonalWorkWithPlans(context,project,before,limit);
        return new WorkItemPage(result.items().stream().map(PersonalWorkPage.Entry::item).toList(),result.nextCursor());
    }
    @Override public PersonalWorkPage unfinishedPersonalWorkWithPlans(TrustedRequestContext context, ProjectRef project, UUID before, int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        access.requireAccess(context, project, ProjectAction.VIEW);
        var actor=context.subject();
        if (!actor.issuer().equals(actor.issuer().strip()) || !actor.subject().equals(actor.subject().strip())) throw new SecurityException("identity cannot be normalized for filtering");
        var tenant=project.tenantId().value();var projectId=project.localId();var args=new java.util.ArrayList<Object>();
        args.add(tenant);args.add(projectId);args.add(actor.issuer());args.add(actor.subject());
        String position="";
        if(before!=null){
            Integer found=jdbc.queryForObject("SELECT COUNT(*) FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY assignee_issuer=BINARY ? AND BINARY assignee_subject=BINARY ? AND id=?",Integer.class,tenant,projectId,actor.issuer(),actor.subject(),before.toString());
            if(found==null || found!=1)throw new IllegalArgumentException("invalid cursor");
            position=" AND (w.created_at,w.id) < (SELECT created_at,id FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?)";
            args.add(tenant);args.add(projectId);args.add(before.toString());
        }
        args.add(limit+1);
        var rows=jdbc.query("SELECT w.id,w.title,w.status,w.version,w.assignee_issuer,w.assignee_subject,w.item_type,p.priority,p.due_date,CASE WHEN w.status='BLOCKED' THEN (SELECT h.reason FROM work_item_history h WHERE h.tenant_id=w.tenant_id AND h.project_id=w.project_id AND h.item_id=w.id AND h.new_status='BLOCKED' ORDER BY h.version DESC LIMIT 1) ELSE NULL END,iter.target_id FROM work_items w LEFT JOIN work_item_iteration_heads iter ON iter.tenant_id=w.tenant_id AND iter.project_id=w.project_id AND iter.item_id=w.id LEFT JOIN work_item_plans p ON p.tenant_id=w.tenant_id AND p.project_id=w.project_id AND p.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND BINARY w.assignee_issuer=BINARY ? AND BINARY w.assignee_subject=BINARY ? AND w.status<>'DONE'"+position+" ORDER BY w.created_at DESC,w.id DESC LIMIT ?",(rs,n)->new PersonalWorkPage.Entry(new WorkItemView(new WorkItemId(UUID.fromString(rs.getString(1))),project,rs.getString(2),WorkItemStatus.valueOf(rs.getString(3)),rs.getLong(4),rs.getString(5),rs.getString(6),WorkItemType.valueOf(rs.getString(7))),rs.getString(8)==null?WorkItemPriority.NORMAL:WorkItemPriority.valueOf(rs.getString(8)),rs.getObject(9,java.time.LocalDate.class),rs.getString(10),rs.getString(11)==null?null:UUID.fromString(rs.getString(11))),args.toArray());
        var selected=rows.subList(0,Math.min(limit,rows.size()));return new PersonalWorkPage(selected,rows.size()>limit?selected.getLast().item().id().value():null);
    }
    @Override public PersonalWorkPage personalWorkPage(TrustedRequestContext context, ProjectRef project, UUID before, int limit) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        var actor = context.subject();
        if (!actor.issuer().equals(actor.issuer().strip()) || !actor.subject().equals(actor.subject().strip())) throw new SecurityException("identity cannot be normalized for filtering");
        var args = new java.util.ArrayList<Object>();
        args.add(project.tenantId().value()); args.add(project.localId()); args.add(actor.issuer()); args.add(actor.subject());
        String position = "";
        if (before != null) {
            Integer found = jdbc.queryForObject("SELECT COUNT(*) FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY assignee_issuer=BINARY ? AND BINARY assignee_subject=BINARY ? AND id=?", Integer.class,
                    project.tenantId().value(), project.localId(), actor.issuer(), actor.subject(), before.toString());
            if (found == null || found != 1) throw new IllegalArgumentException("invalid cursor");
            position = " AND (w.created_at,w.id) < (SELECT created_at,id FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?)";
            args.add(project.tenantId().value()); args.add(project.localId()); args.add(before.toString());
        }
        args.add(limit + 1);
        var rows = jdbc.query("SELECT w.id,w.title,w.status,w.version,w.assignee_issuer,w.assignee_subject,w.item_type,p.priority,p.due_date,CASE WHEN w.status='BLOCKED' THEN (SELECT h.reason FROM work_item_history h WHERE h.tenant_id=w.tenant_id AND h.project_id=w.project_id AND h.item_id=w.id AND h.new_status='BLOCKED' ORDER BY h.version DESC LIMIT 1) ELSE NULL END,iter.target_id FROM work_items w LEFT JOIN work_item_iteration_heads iter ON iter.tenant_id=w.tenant_id AND iter.project_id=w.project_id AND iter.item_id=w.id LEFT JOIN work_item_plans p ON p.tenant_id=w.tenant_id AND p.project_id=w.project_id AND p.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND BINARY w.assignee_issuer=BINARY ? AND BINARY w.assignee_subject=BINARY ?" + position + " ORDER BY w.created_at DESC,w.id DESC LIMIT ?",
                (rs,n) -> new PersonalWorkPage.Entry(new WorkItemView(new WorkItemId(UUID.fromString(rs.getString(1))), project, rs.getString(2), WorkItemStatus.valueOf(rs.getString(3)), rs.getLong(4), rs.getString(5), rs.getString(6), WorkItemType.valueOf(rs.getString(7))), rs.getString(8) == null ? WorkItemPriority.NORMAL : WorkItemPriority.valueOf(rs.getString(8)), rs.getObject(9, java.time.LocalDate.class),rs.getString(10),rs.getString(11)==null?null:UUID.fromString(rs.getString(11))), args.toArray());
        var selected = rows.subList(0, Math.min(limit, rows.size()));
        return new PersonalWorkPage(selected, rows.size() > limit ? selected.getLast().item().id().value() : null);
    }
    @Override public WorkItemView get(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows = jdbc.query("SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                (rs,n) -> new WorkItemView(id, project, rs.getString(1), WorkItemStatus.valueOf(rs.getString(2)), rs.getLong(3), rs.getString(4), rs.getString(5), WorkItemType.valueOf(rs.getString(6))), project.tenantId().value(), project.localId(), id.value().toString());
        return rows.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("work item not found"));
    }
    @Override public WorkItemView transition(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemStatus next) {
        return transition(context, project, id, expectedVersion, next, null);
    }
    @Override public WorkItemView transition(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemStatus next, String reason) {
        Objects.requireNonNull(next); Objects.requireNonNull(id);
        if (expectedVersion < 1) throw new IllegalArgumentException("invalid version");
        if (reason != null && reason.strip().length() > 1000) throw new IllegalArgumentException("reason too long");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        return transactions.execute(tx -> {
            var rows = jdbc.query("SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                    (rs, n) -> new WorkItemView(id, project, rs.getString(1), WorkItemStatus.valueOf(rs.getString(2)), rs.getLong(3), rs.getString(4), rs.getString(5), WorkItemType.valueOf(rs.getString(6))),
                    project.tenantId().value(), project.localId(), id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var previous = rows.getFirst();
            if (previous.version() != expectedVersion) throw new WorkItemConflictException();
            if (!previous.status().canMoveTo(next)) throw new IllegalArgumentException("invalid transition");
            if (next == WorkItemStatus.READY_FOR_TEST || (previous.type() == WorkItemType.DEFECT && next == WorkItemStatus.DONE)) throw new IllegalArgumentException("use defect verification workflow");
            boolean needsReason = next == WorkItemStatus.BLOCKED || previous.status() == WorkItemStatus.READY_FOR_TEST;
            if (needsReason && (reason == null || reason.isBlank())) throw new IllegalArgumentException("reason required");
            if (!needsReason && reason != null && !reason.isBlank()) throw new IllegalArgumentException("unexpected reason");
            String recordedReason = needsReason ? reason.strip() : null;
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            long version = Math.addExact(expectedVersion, 1);
            var developer = previous.status() == WorkItemStatus.READY_FOR_TEST ? originalDeveloper(project, id) : null;
            String nextIssuer = developer == null ? previous.assigneeIssuer() : developer.issuer(); String nextSubject = developer == null ? previous.assigneeSubject() : developer.subject();
            int changed = jdbc.update("UPDATE work_items SET status=?,assignee_issuer=?,assignee_subject=?,version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? AND version=?",
                    next.name(), nextIssuer, nextSubject, version, project.tenantId().value(), project.localId(), id.value().toString(), expectedVersion);
            if (changed != 1) throw new WorkItemConflictException();
            if (!Objects.equals(previous.assigneeIssuer(), nextIssuer) || !Objects.equals(previous.assigneeSubject(), nextSubject)) saveAssignmentHistory(context, project, id, version, previous.assigneeIssuer(), previous.assigneeSubject(), nextIssuer, nextSubject);
            jdbc.update("INSERT INTO work_item_history (tenant_id,project_id,item_id,version,old_status,new_status,actor_issuer,actor_subject,occurred_at,reason) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6),?)", project.tenantId().value(), project.localId(),
                    id.value().toString(), version, previous.status().name(), next.name(), context.subject().issuer(), context.subject().subject(), recordedReason);
            return new WorkItemView(id, project, previous.title(), next, version, nextIssuer, nextSubject, previous.type());
        });
    }
    @Override public WorkItemView submitDefectForVerification(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, SubjectRef reviewer) {
        Objects.requireNonNull(project); Objects.requireNonNull(id); Objects.requireNonNull(reviewer);
        if (expectedVersion < 1 || !reviewer.active() || reviewer.issuer().length() > 255 || reviewer.subject().length() > 255) throw new IllegalArgumentException("invalid reviewer");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        if (!eligibility.canPerform(reviewer, project, ProjectAction.VERIFY_DEFECT)) throw new IllegalArgumentException("reviewer unavailable");
        return transactions.execute(tx -> {
            var rows = jdbc.query("SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs,n) -> new WorkItemView(id, project, rs.getString(1), WorkItemStatus.valueOf(rs.getString(2)), rs.getLong(3), rs.getString(4), rs.getString(5), WorkItemType.valueOf(rs.getString(6))), project.tenantId().value(), project.localId(), id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var old = rows.getFirst();
            if (old.version() != expectedVersion) throw new WorkItemConflictException();
            if (old.type() != WorkItemType.DEFECT || old.status() != WorkItemStatus.IN_PROGRESS) throw new IllegalArgumentException("defect not in progress");
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            if (!eligibility.canPerform(reviewer, project, ProjectAction.VERIFY_DEFECT)) throw new IllegalArgumentException("reviewer unavailable");
            long version = Math.addExact(expectedVersion, 1);
            jdbc.update("UPDATE work_items SET status=?,assignee_issuer=?,assignee_subject=?,version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?", WorkItemStatus.READY_FOR_TEST.name(), reviewer.issuer(), reviewer.subject(), version, project.tenantId().value(), project.localId(), id.value().toString());
            jdbc.update("INSERT INTO work_item_history (tenant_id,project_id,item_id,version,old_status,new_status,actor_issuer,actor_subject,occurred_at,reason) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6),NULL)", project.tenantId().value(), project.localId(), id.value().toString(), version, old.status().name(), WorkItemStatus.READY_FOR_TEST.name(), context.subject().issuer(), context.subject().subject());
            saveAssignmentHistory(context, project, id, version, old.assigneeIssuer(), old.assigneeSubject(), reviewer.issuer(), reviewer.subject());
            return new WorkItemView(id, project, old.title(), WorkItemStatus.READY_FOR_TEST, version, reviewer.issuer(), reviewer.subject(), old.type());
        });
    }
    private void saveAssignmentHistory(TrustedRequestContext context, ProjectRef project, WorkItemId id, long version, String oldIssuer, String oldSubject, String newIssuer, String newSubject) {
        jdbc.update("INSERT INTO work_item_assignment_history VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", project.tenantId().value(), project.localId(), id.value().toString(), version, oldIssuer, oldSubject, newIssuer, newSubject, context.subject().issuer(), context.subject().subject());
    }
    private SubjectRef originalDeveloper(ProjectRef project, WorkItemId id) {
        record Identity(String issuer, String subject) {}
        var rows = jdbc.query("SELECT a.old_issuer,a.old_subject FROM work_item_history h JOIN work_item_assignment_history a ON a.tenant_id=h.tenant_id AND a.project_id=h.project_id AND a.item_id=h.item_id AND a.version=h.version WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND h.item_id=? AND h.new_status=? ORDER BY h.version DESC LIMIT 1",
                (rs,n) -> new Identity(rs.getString(1), rs.getString(2)), project.tenantId().value(), project.localId(), id.value().toString(), WorkItemStatus.READY_FOR_TEST.name());
        if (rows.isEmpty() || rows.getFirst().issuer() == null || rows.getFirst().subject() == null) return null;
        var value = new SubjectRef(rows.getFirst().issuer(), rows.getFirst().subject(), true);
        return eligibility.canPerform(value, project, ProjectAction.UPDATE_WORK_ITEM) ? value : null;
    }
    @Override public WorkItemView verifyDefect(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, DefectVerificationResult result, String notes) {
        Objects.requireNonNull(project); Objects.requireNonNull(id); Objects.requireNonNull(result);
        if (expectedVersion < 1 || notes == null || notes.isBlank() || notes.strip().length() > 1000) throw new IllegalArgumentException("verification notes required");
        access.requireAccess(context, project, ProjectAction.VIEW); access.requireAccess(context, project, ProjectAction.VERIFY_DEFECT);
        return transactions.execute(tx -> {
            var rows = jdbc.query("SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs,n) -> new WorkItemView(id, project, rs.getString(1), WorkItemStatus.valueOf(rs.getString(2)), rs.getLong(3), rs.getString(4), rs.getString(5), WorkItemType.valueOf(rs.getString(6))), project.tenantId().value(), project.localId(), id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var item = rows.getFirst();
            if (item.version() != expectedVersion) throw new WorkItemConflictException();
            if (item.type() != WorkItemType.DEFECT || item.status() != WorkItemStatus.READY_FOR_TEST) throw new IllegalArgumentException("defect not ready for verification");
            access.requireAccess(context, project, ProjectAction.VIEW); access.requireAccess(context, project, ProjectAction.VERIFY_DEFECT);
            var next = result == DefectVerificationResult.PASS ? WorkItemStatus.DONE : WorkItemStatus.IN_PROGRESS;
            var developer = result == DefectVerificationResult.FAIL ? originalDeveloper(project, id) : null;
            String issuer = developer == null ? item.assigneeIssuer() : developer.issuer(); String subject = developer == null ? item.assigneeSubject() : developer.subject();
            long version = Math.addExact(expectedVersion, 1); String text = notes.strip();
            jdbc.update("UPDATE work_items SET status=?,assignee_issuer=?,assignee_subject=?,version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?", next.name(), issuer, subject, version, project.tenantId().value(), project.localId(), id.value().toString());
            if (!Objects.equals(issuer, item.assigneeIssuer()) || !Objects.equals(subject, item.assigneeSubject())) saveAssignmentHistory(context, project, id, version, item.assigneeIssuer(), item.assigneeSubject(), issuer, subject);
            jdbc.update("INSERT INTO defect_verifications VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", project.tenantId().value(), project.localId(), id.value().toString(), version, result.name(), text, context.subject().issuer(), context.subject().subject());
            jdbc.update("INSERT INTO work_item_history (tenant_id,project_id,item_id,version,old_status,new_status,actor_issuer,actor_subject,occurred_at,reason) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6),?)", project.tenantId().value(), project.localId(), id.value().toString(), version, item.status().name(), next.name(), context.subject().issuer(), context.subject().subject(), (result == DefectVerificationResult.PASS ? "复测通过" : "复测未通过"));
            return new WorkItemView(id, project, item.title(), next, version, issuer, subject, item.type());
        });
    }
    @Override public List<DefectVerification> defectVerifications(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        var item = get(context, project, id);
        if (item.type() != WorkItemType.DEFECT) throw new IllegalArgumentException("not a defect");
        var result = jdbc.query("SELECT version,result,notes,actor_issuer,actor_subject,occurred_at FROM defect_verifications WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs,n) -> new DefectVerification(rs.getLong(1), DefectVerificationResult.valueOf(rs.getString(2)), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))).toInstant()), project.tenantId().value(), project.localId(), id.value().toString());
        access.requireAccess(context, project, ProjectAction.VIEW);
        return result;
    }
    @Override public WorkItemView assign(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, SubjectRef assignee) {
        Objects.requireNonNull(id); Objects.requireNonNull(project);
        if (expectedVersion < 1) throw new IllegalArgumentException("invalid version");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        if (assignee != null && (!assignee.active() || assignee.issuer().length() > 255 || assignee.subject().length() > 255 || !eligibility.canView(assignee, project)))
            throw new IllegalArgumentException("assignee unavailable");
        return transactions.execute(tx -> {
            var rows = jdbc.query("SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs,n) -> new WorkItemView(id, project, rs.getString(1), WorkItemStatus.valueOf(rs.getString(2)), rs.getLong(3), rs.getString(4), rs.getString(5), WorkItemType.valueOf(rs.getString(6))),
                    project.tenantId().value(), project.localId(), id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var old = rows.getFirst();
            if (old.version() != expectedVersion) throw new WorkItemConflictException();
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            if (assignee != null && !eligibility.canView(assignee, project)) throw new IllegalArgumentException("assignee unavailable");
            String issuer = assignee == null ? null : assignee.issuer(); String subject = assignee == null ? null : assignee.subject();
            if (Objects.equals(old.assigneeIssuer(), issuer) && Objects.equals(old.assigneeSubject(), subject)) return old;
            long version = Math.addExact(expectedVersion, 1);
            jdbc.update("UPDATE work_items SET assignee_issuer=?,assignee_subject=?,version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? AND version=?", issuer, subject, version, project.tenantId().value(), project.localId(), id.value().toString(), expectedVersion);
            jdbc.update("INSERT INTO work_item_assignment_history VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", project.tenantId().value(), project.localId(), id.value().toString(), version, old.assigneeIssuer(), old.assigneeSubject(), issuer, subject, context.subject().issuer(), context.subject().subject());
            return new WorkItemView(id, project, old.title(), old.status(), version, issuer, subject, old.type());
        });
    }
    @Override public List<WorkItemAssignmentEntry> assignmentHistory(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT version,old_issuer,old_subject,new_issuer,new_subject,actor_issuer,actor_subject,occurred_at FROM work_item_assignment_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs,n) -> new WorkItemAssignmentEntry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))).toInstant()), project.tenantId().value(), project.localId(), id.value().toString());
    }
    @Override public WorkItemView linkRequirement(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, UUID requirementId, long requirementVersion) {
        Objects.requireNonNull(requirementId);
        if (requirementVersion < 1) throw new IllegalArgumentException("invalid requirement version");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        requirements.verify(context, project, requirementId, requirementVersion);
        return changeRequirementLink(context, project, id, expectedVersion, new WorkItemRequirementLink(requirementId, requirementVersion));
    }
    @Override public WorkItemView unlinkRequirement(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        return changeRequirementLink(context, project, id, expectedVersion, null);
    }
    private WorkItemView changeRequirementLink(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemRequirementLink next) {
        Objects.requireNonNull(id); Objects.requireNonNull(project);
        if (expectedVersion < 1) throw new IllegalArgumentException("invalid version");
        return transactions.execute(tx -> {
            var rows = jdbc.query("SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs,n) -> new WorkItemView(id, project, rs.getString(1), WorkItemStatus.valueOf(rs.getString(2)), rs.getLong(3), rs.getString(4), rs.getString(5), WorkItemType.valueOf(rs.getString(6))), project.tenantId().value(), project.localId(), id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var item = rows.getFirst();
            if (item.version() != expectedVersion) throw new WorkItemConflictException();
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            if (next != null) requirements.verify(context, project, next.requirementId(), next.requirementVersion());
            var old = findRequirementLink(project, id);
            if (Objects.equals(old, next)) return item;
            long version = Math.addExact(expectedVersion, 1);
            jdbc.update("UPDATE work_items SET version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?", version, project.tenantId().value(), project.localId(), id.value().toString());
            jdbc.update("DELETE FROM work_item_requirement_links WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?", project.tenantId().value(), project.localId(), id.value().toString());
            if (next != null) jdbc.update("INSERT INTO work_item_requirement_links VALUES (?,?,?,?,?)", project.tenantId().value(), project.localId(), id.value().toString(), next.requirementId().toString(), next.requirementVersion());
            jdbc.update("INSERT INTO work_item_requirement_link_history VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", project.tenantId().value(), project.localId(), id.value().toString(), version,
                    old == null ? null : old.requirementId().toString(), old == null ? null : old.requirementVersion(), next == null ? null : next.requirementId().toString(), next == null ? null : next.requirementVersion(), context.subject().issuer(), context.subject().subject());
            return new WorkItemView(id, project, item.title(), item.status(), version, item.assigneeIssuer(), item.assigneeSubject(), item.type());
        });
    }
    @Override public WorkItemRequirementLink requirementLink(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return findRequirementLink(project, id);
    }
    @Override public RequirementWorkItemPage linkedWorkItems(TrustedRequestContext context, ProjectRef project, UUID requirementId, UUID after, int limit) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        Objects.requireNonNull(requirementId);
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        var cursor = after == null ? null : after.toString();
        var rows = jdbc.query("SELECT w.id,w.title,w.status,w.version,w.assignee_issuer,w.assignee_subject,w.item_type,l.requirement_version FROM work_item_requirement_links l JOIN work_items w ON w.tenant_id=l.tenant_id AND w.project_id=l.project_id AND w.id=l.item_id WHERE BINARY l.tenant_id=BINARY ? AND BINARY l.project_id=BINARY ? AND l.requirement_id=? AND (? IS NULL OR l.item_id > ?) ORDER BY l.item_id LIMIT ?",
                (rs,n) -> new RequirementWorkItemPage.Entry(new WorkItemView(new WorkItemId(UUID.fromString(rs.getString(1))), project, rs.getString(2), WorkItemStatus.valueOf(rs.getString(3)), rs.getLong(4), rs.getString(5), rs.getString(6), WorkItemType.valueOf(rs.getString(7))), rs.getLong(8)), project.tenantId().value(), project.localId(), requirementId.toString(), cursor, cursor, limit + 1);
        var selected = rows.subList(0, Math.min(limit, rows.size()));
        return new RequirementWorkItemPage(selected, rows.size() > limit ? selected.getLast().item().id().value() : null);
    }
    private WorkItemRequirementLink findRequirementLink(ProjectRef project, WorkItemId id) {
        return jdbc.query("SELECT requirement_id,requirement_version FROM work_item_requirement_links WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",
                (rs,n) -> new WorkItemRequirementLink(UUID.fromString(rs.getString(1)), rs.getLong(2)), project.tenantId().value(), project.localId(), id.value().toString()).stream().findFirst().orElse(null);
    }
    @Override public List<WorkItemRequirementLinkEvent> requirementLinkHistory(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT version,old_requirement_id,old_requirement_version,new_requirement_id,new_requirement_version,actor_issuer,actor_subject,occurred_at FROM work_item_requirement_link_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs,n) -> new WorkItemRequirementLinkEvent(rs.getLong(1), nullableUuid(rs.getString(2)), rs.getObject(3, Long.class), nullableUuid(rs.getString(4)), rs.getObject(5, Long.class), rs.getString(6), rs.getString(7), rs.getTimestamp(8, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))).toInstant()), project.tenantId().value(), project.localId(), id.value().toString());
    }
    private static UUID nullableUuid(String value) { return value == null ? null : UUID.fromString(value); }
    @Override public WorkItemDetailsView details(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows = jdbc.query("SELECT w.version,d.description,d.reproduction,d.expected_result,d.actual_result FROM work_items w LEFT JOIN work_item_details d ON d.tenant_id=w.tenant_id AND d.project_id=w.project_id AND d.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND w.id=?",
                (rs,n) -> new WorkItemDetailsView(rs.getLong(1), new WorkItemDetails(rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5))), project.tenantId().value(), project.localId(), id.value().toString());
        return rows.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("work item not found"));
    }
    @Override public WorkItemView updateDetails(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemDetails next) {
        Objects.requireNonNull(id); Objects.requireNonNull(project); Objects.requireNonNull(next);
        if (expectedVersion < 1) throw new IllegalArgumentException("invalid version");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        return transactions.execute(tx -> {
            var rows = jdbc.query("SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs,n) -> new WorkItemView(id, project, rs.getString(1), WorkItemStatus.valueOf(rs.getString(2)), rs.getLong(3), rs.getString(4), rs.getString(5), WorkItemType.valueOf(rs.getString(6))), project.tenantId().value(), project.localId(), id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var item = rows.getFirst();
            if (item.version() != expectedVersion) throw new WorkItemConflictException();
            if (item.type() != WorkItemType.DEFECT && (!next.reproduction().isBlank() || !next.expected().isBlank() || !next.actual().isBlank())) throw new IllegalArgumentException("defect fields require defect type");
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            var old = findDetails(project, id);
            if (old.equals(next)) return item;
            long version = Math.addExact(expectedVersion, 1);
            jdbc.update("UPDATE work_items SET version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?", version, project.tenantId().value(), project.localId(), id.value().toString());
            jdbc.update("DELETE FROM work_item_details WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?", project.tenantId().value(), project.localId(), id.value().toString());
            jdbc.update("INSERT INTO work_item_details VALUES (?,?,?,?,?,?,?)", project.tenantId().value(), project.localId(), id.value().toString(), next.description(), next.reproduction(), next.expected(), next.actual());
            jdbc.update("INSERT INTO work_item_detail_history VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", project.tenantId().value(), project.localId(), id.value().toString(), version,
                    old.description(), old.reproduction(), old.expected(), old.actual(), next.description(), next.reproduction(), next.expected(), next.actual(), context.subject().issuer(), context.subject().subject());
            return new WorkItemView(id, project, item.title(), item.status(), version, item.assigneeIssuer(), item.assigneeSubject(), item.type());
        });
    }
    private WorkItemDetails findDetails(ProjectRef project, WorkItemId id) {
        return jdbc.query("SELECT description,reproduction,expected_result,actual_result FROM work_item_details WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",
                (rs,n) -> new WorkItemDetails(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), project.tenantId().value(), project.localId(), id.value().toString()).stream().findFirst().orElse(WorkItemDetails.empty());
    }
    @Override public List<WorkItemDetailHistoryEntry> detailHistory(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT version,old_description,old_reproduction,old_expected,old_actual,new_description,new_reproduction,new_expected,new_actual,actor_issuer,actor_subject,occurred_at FROM work_item_detail_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs,n) -> new WorkItemDetailHistoryEntry(rs.getLong(1), new WorkItemDetails(rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)), new WorkItemDetails(rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9)), rs.getString(10), rs.getString(11), rs.getTimestamp(12, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))).toInstant()), project.tenantId().value(), project.localId(), id.value().toString());
    }
    @Override public WorkItemEstimateView estimate(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows = jdbc.query("SELECT w.version,e.hours FROM work_items w LEFT JOIN work_item_estimates e ON e.tenant_id=w.tenant_id AND e.project_id=w.project_id AND e.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND w.id=?",
                (rs,n) -> new WorkItemEstimateView(rs.getLong(1), rs.getBigDecimal(2)), project.tenantId().value(), project.localId(), id.value().toString());
        return rows.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("work item not found"));
    }
    @Override public WorkItemView updateEstimate(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, java.math.BigDecimal hours) {
        Objects.requireNonNull(project); Objects.requireNonNull(id);
        if (expectedVersion < 1 || (hours != null && (hours.signum() <= 0 || hours.compareTo(new java.math.BigDecimal("999999.99")) > 0 || hours.stripTrailingZeros().scale() > 2))) throw new IllegalArgumentException("invalid estimate");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        return transactions.execute(tx -> {
            var rows = jdbc.query("SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs,n) -> new WorkItemView(id, project, rs.getString(1), WorkItemStatus.valueOf(rs.getString(2)), rs.getLong(3), rs.getString(4), rs.getString(5), WorkItemType.valueOf(rs.getString(6))), project.tenantId().value(), project.localId(), id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var item = rows.getFirst();
            if (item.version() != expectedVersion) throw new WorkItemConflictException();
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            var existing = jdbc.query("SELECT hours FROM work_item_estimates WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?", (rs,n) -> rs.getBigDecimal(1), project.tenantId().value(), project.localId(), id.value().toString());
            var previous = existing.isEmpty() ? null : existing.getFirst();
            if ((previous == null && hours == null) || (previous != null && hours != null && previous.compareTo(hours) == 0)) return item;
            long version = Math.addExact(expectedVersion, 1);
            jdbc.update("UPDATE work_items SET version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?", version, project.tenantId().value(), project.localId(), id.value().toString());
            jdbc.update("DELETE FROM work_item_estimates WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?", project.tenantId().value(), project.localId(), id.value().toString());
            if (hours != null) jdbc.update("INSERT INTO work_item_estimates VALUES (?,?,?,?)", project.tenantId().value(), project.localId(), id.value().toString(), hours);
            jdbc.update("INSERT INTO work_item_estimate_history VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", project.tenantId().value(), project.localId(), id.value().toString(), version, previous, hours, context.subject().issuer(), context.subject().subject());
            return new WorkItemView(id, project, item.title(), item.status(), version, item.assigneeIssuer(), item.assigneeSubject(), item.type());
        });
    }
    @Override public List<WorkItemEstimateHistoryEntry> estimateHistory(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        estimate(context, project, id);
        return jdbc.query("SELECT version,previous_hours,current_hours,actor_issuer,actor_subject,occurred_at FROM work_item_estimate_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs,n) -> new WorkItemEstimateHistoryEntry(rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))).toInstant()), project.tenantId().value(), project.localId(), id.value().toString());
    }
    @Override public WorkItemPlanView plan(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows = jdbc.query("SELECT w.version,w.title,p.priority,p.start_date,p.due_date FROM work_items w LEFT JOIN work_item_plans p ON p.tenant_id=w.tenant_id AND p.project_id=w.project_id AND p.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND w.id=?",
                (rs,n) -> new WorkItemPlanView(rs.getLong(1), new WorkItemPlan(rs.getString(2), rs.getString(3) == null ? WorkItemPriority.NORMAL : WorkItemPriority.valueOf(rs.getString(3)), rs.getObject(4, java.time.LocalDate.class), rs.getObject(5, java.time.LocalDate.class))), project.tenantId().value(), project.localId(), id.value().toString());
        return rows.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("work item not found"));
    }
    @Override public WorkItemView updatePlan(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemPlan next) {
        Objects.requireNonNull(project); Objects.requireNonNull(id); Objects.requireNonNull(next);
        if (expectedVersion < 1) throw new IllegalArgumentException("invalid version");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        return transactions.execute(tx -> {
            var rows = jdbc.query("SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs,n) -> new WorkItemView(id, project, rs.getString(1), WorkItemStatus.valueOf(rs.getString(2)), rs.getLong(3), rs.getString(4), rs.getString(5), WorkItemType.valueOf(rs.getString(6))), project.tenantId().value(), project.localId(), id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var item = rows.getFirst();
            if (item.version() != expectedVersion) throw new WorkItemConflictException();
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            var old = findPlan(project, id, item.title());
            if (old.equals(next)) return item;
            long version = Math.addExact(expectedVersion, 1);
            jdbc.update("UPDATE work_items SET title=?,version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?", next.title(), version, project.tenantId().value(), project.localId(), id.value().toString());
            jdbc.update("DELETE FROM work_item_plans WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?", project.tenantId().value(), project.localId(), id.value().toString());
            jdbc.update("INSERT INTO work_item_plans VALUES (?,?,?,?,?,?)", project.tenantId().value(), project.localId(), id.value().toString(), next.priority().name(), next.startDate(), next.dueDate());
            jdbc.update("INSERT INTO work_item_plan_history VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", project.tenantId().value(), project.localId(), id.value().toString(), version,
                    old.title(), old.priority().name(), old.startDate(), old.dueDate(), next.title(), next.priority().name(), next.startDate(), next.dueDate(), context.subject().issuer(), context.subject().subject());
            return new WorkItemView(id, project, next.title(), item.status(), version, item.assigneeIssuer(), item.assigneeSubject(), item.type());
        });
    }
    private WorkItemPlan findPlan(ProjectRef project, WorkItemId id, String title) {
        return jdbc.query("SELECT priority,start_date,due_date FROM work_item_plans WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",
                (rs,n) -> new WorkItemPlan(title, WorkItemPriority.valueOf(rs.getString(1)), rs.getObject(2, java.time.LocalDate.class), rs.getObject(3, java.time.LocalDate.class)), project.tenantId().value(), project.localId(), id.value().toString()).stream().findFirst().orElse(new WorkItemPlan(title, WorkItemPriority.NORMAL, null, null));
    }
    @Override public List<WorkItemPlanHistoryEntry> planHistory(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT version,old_title,old_priority,old_start,old_due,new_title,new_priority,new_start,new_due,actor_issuer,actor_subject,occurred_at FROM work_item_plan_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs,n) -> new WorkItemPlanHistoryEntry(rs.getLong(1), new WorkItemPlan(rs.getString(2), WorkItemPriority.valueOf(rs.getString(3)), rs.getObject(4, java.time.LocalDate.class), rs.getObject(5, java.time.LocalDate.class)), new WorkItemPlan(rs.getString(6), WorkItemPriority.valueOf(rs.getString(7)), rs.getObject(8, java.time.LocalDate.class), rs.getObject(9, java.time.LocalDate.class)), rs.getString(10), rs.getString(11), rs.getTimestamp(12, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))).toInstant()), project.tenantId().value(), project.localId(), id.value().toString());
    }
    @Override public WorkItemComment addComment(TrustedRequestContext context, ProjectRef project, WorkItemId item, UUID id, String body) {
        Objects.requireNonNull(project); Objects.requireNonNull(item); Objects.requireNonNull(id);
        if (body == null || body.isBlank() || body.getBytes(StandardCharsets.UTF_8).length > 65535) throw new IllegalArgumentException("invalid comment");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        return transactions.execute(tx -> {
            var exists = jdbc.queryForObject("SELECT COUNT(*) FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?", Integer.class, project.tenantId().value(), project.localId(), item.value().toString());
            if (exists == null || exists != 1) throw new IllegalArgumentException("work item not found");
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            try {
                jdbc.update("INSERT INTO work_item_comments VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", project.tenantId().value(), project.localId(), item.value().toString(), id.toString(), body, context.subject().issuer(), context.subject().subject());
            } catch (DuplicateKeyException ignored) { }
            var row = jdbc.queryForObject("SELECT body,actor_issuer,actor_subject,created_at FROM work_item_comments WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? AND id=? FOR UPDATE",
                (rs,n) -> new WorkItemComment(id, rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))).toInstant()), project.tenantId().value(), project.localId(), item.value().toString(), id.toString());
            if (row == null || !body.equals(row.body()) || !context.subject().issuer().equals(row.actorIssuer()) || !context.subject().subject().equals(row.actorSubject())) throw new WorkItemConflictException();
            return row;
        });
    }
    @Override public List<WorkItemComment> comments(TrustedRequestContext context, ProjectRef project, WorkItemId item) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT id,body,actor_issuer,actor_subject,created_at FROM work_item_comments WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY created_at DESC,id DESC LIMIT 100",
            (rs,n) -> new WorkItemComment(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))).toInstant()), project.tenantId().value(), project.localId(), item.value().toString());
    }
    @Override public WorkItemCommentPage commentPage(TrustedRequestContext context, ProjectRef project, WorkItemId item, UUID before, int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        access.requireAccess(context, project, ProjectAction.VIEW);
        String tenant = project.tenantId().value(), projectId = project.localId(), itemId = item.value().toString();
        if (before != null) {
            Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM work_item_comments WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? AND id=?", Integer.class, tenant, projectId, itemId, before.toString());
            if (exists == null || exists != 1) throw new IllegalArgumentException("invalid cursor");
        }
        String base = "SELECT id,body,actor_issuer,actor_subject,created_at FROM work_item_comments WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?";
        String position = before == null ? "" : " AND (created_at,id) < (SELECT created_at,id FROM work_item_comments WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? AND id=?)";
        var args = before == null ? new Object[]{tenant, projectId, itemId, limit + 1} : new Object[]{tenant, projectId, itemId, tenant, projectId, itemId, before.toString(), limit + 1};
        var rows = jdbc.query(base + position + " ORDER BY created_at DESC,id DESC LIMIT ?",
            (rs,n) -> new WorkItemComment(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))).toInstant()), args);
        var selected = rows.subList(0, Math.min(limit, rows.size()));
        return new WorkItemCommentPage(selected, rows.size() > limit ? selected.getLast().id() : null);
    }
    @Override public List<WorkItemStatusActivity> recentStatusChanges(TrustedRequestContext context, ProjectRef project, int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid limit");
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT h.item_id,w.title,w.item_type,h.version,h.old_status,h.new_status,h.actor_subject,h.occurred_at FROM work_item_history h JOIN work_items w ON w.tenant_id=h.tenant_id AND w.project_id=h.project_id AND w.id=h.item_id WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? ORDER BY h.occurred_at DESC,h.item_id DESC,h.version DESC LIMIT ?",
            (rs,n) -> new WorkItemStatusActivity(new WorkItemId(UUID.fromString(rs.getString(1))), rs.getString(2), WorkItemType.valueOf(rs.getString(3)), rs.getLong(4), WorkItemStatus.valueOf(rs.getString(5)), WorkItemStatus.valueOf(rs.getString(6)), rs.getString(7), rs.getTimestamp(8, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))).toInstant()), project.tenantId().value(), project.localId(), limit);
    }
    @Override public List<WorkItemHistoryEntry> history(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT version,old_status,new_status,actor_issuer,actor_subject,occurred_at,reason FROM work_item_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs, n) -> new WorkItemHistoryEntry(rs.getLong(1), WorkItemStatus.valueOf(rs.getString(2)), WorkItemStatus.valueOf(rs.getString(3)),
                        rs.getString(4), rs.getString(5), rs.getTimestamp(6, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))).toInstant(), rs.getString(7)),
                project.tenantId().value(), project.localId(), id.value().toString());
    }
}
