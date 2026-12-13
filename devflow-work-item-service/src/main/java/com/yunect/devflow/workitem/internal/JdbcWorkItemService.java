package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.Calendar;
import java.util.TimeZone;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcWorkItemService
        implements IdempotentWorkItemCommandService,
                InitialWorkItemCreationService,
                StandaloneInitialWorkItemCreationService,
                WorkItemQueryService,
                WorkItemStatusService,
                WorkItemAssignmentService,
                WorkItemRequirementLinkService,
                WorkItemDetailsService,
                WorkItemPlanService,
                WorkItemCommentService {
    private final JdbcTemplate jdbc;
    private final ProjectAccessPort access;
    private final ProjectSubjectEligibilityPort eligibility;
    private final RequirementReferenceVerifier requirements;
    private final TransactionTemplate transactions;
    /** Comment handling lives in its own class; this service delegates for backwards compatibility. */
    private final JdbcWorkItemCommentService comments;

    public JdbcWorkItemService(DataSource dataSource, ProjectAccessPort access) {
        this(dataSource, access, (subject, project) -> false);
    }

    public JdbcWorkItemService(
            DataSource dataSource, ProjectAccessPort access, ProjectSubjectEligibilityPort eligibility) {
        this(dataSource, access, eligibility, (actor, project, id, version) -> {
            throw new IllegalArgumentException("requirement module unavailable");
        });
    }

    public JdbcWorkItemService(
            DataSource dataSource,
            ProjectAccessPort access,
            ProjectSubjectEligibilityPort eligibility,
            RequirementReferenceVerifier requirements) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(dataSource));
        this.access = Objects.requireNonNull(access);
        this.eligibility = Objects.requireNonNull(eligibility);
        this.requirements = Objects.requireNonNull(requirements);
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        this.comments = new JdbcWorkItemCommentService(jdbc, access, transactions);
    }

    @Override
    public WorkItemView create(TrustedRequestContext context, CreateWorkItemCommand command) {
        return create(context, new WorkItemId(UUID.randomUUID()), command);
    }

    @Override
    public WorkItemView createWithInitialPlan(
            TrustedRequestContext context, WorkItemId id, InitialWorkItemPlan initial) {
        Objects.requireNonNull(initial);
        return createInitial(
                context,
                id,
                initial.command(),
                initial.assignee(),
                initial.startDate(),
                initial.dueDate(),
                initial.sourceRequirement(),
                initial.sourceVersion(),
                initial.priority(), null);
    }

    @Override
    public WorkItemView createStandaloneWithInitialPlan(
            TrustedRequestContext context, WorkItemId id, StandaloneInitialWorkItemPlan initial) {
        Objects.requireNonNull(initial);
        return createInitial(
                context,
                id,
                initial.command(),
                initial.assignee(),
                initial.startDate(),
                initial.dueDate(),
                null,
                null,
                initial.priority(), initial.severity());
    }

    private WorkItemView createInitial(
            TrustedRequestContext context,
            WorkItemId id,
            CreateWorkItemCommand command,
            SubjectRef assignee,
            java.time.LocalDate startDate,
            java.time.LocalDate dueDate,
            UUID sourceRequirement,
            Long sourceVersion,
            WorkItemPriority priority, Severity severity) {
        Objects.requireNonNull(context);
        Objects.requireNonNull(id);
        var project = command.project();
        if (severity != null && command.type() != WorkItemType.DEFECT) throw new IllegalArgumentException("severity requires defect");
        access.requireAccess(context, project, ProjectAction.CREATE_WORK_ITEM);
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        if (command.title().length() > 255 || command.title().getBytes(StandardCharsets.UTF_8).length > 1020)
            throw new IllegalArgumentException("title too long");
        // A previous attempt may already have committed before this eligibility check.
        if (assignee != null && !eligibility.canView(assignee, project))
            throw new WorkItemAssigneeUnavailableException();
        String tenant = project.tenantId().value(),
                projectId = project.localId(),
                itemId = id.value().toString();
        String issuer = assignee == null ? null : assignee.issuer(),
                subject = assignee == null ? null : assignee.subject();
        try {
            transactions.executeWithoutResult(tx -> {
                access.requireAccess(context, project, ProjectAction.CREATE_WORK_ITEM);
                access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
                if (assignee != null && !eligibility.canView(assignee, project))
                    throw new WorkItemAssigneeUnavailableException();
                jdbc.update(
                        "INSERT INTO work_items (id,tenant_id,project_id,title,original_title,creator_issuer,creator_subject,item_type,assignee_issuer,assignee_subject,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                        itemId,
                        tenant,
                        projectId,
                        command.title(),
                        command.title(),
                        context.subject().issuer(),
                        context.subject().subject(),
                        command.type().name(),
                        issuer,
                        subject);
                jdbc.update(
                        "INSERT INTO work_item_initial_plans (item_id,tenant_id,project_id,actor_issuer,actor_subject,assignee_issuer,assignee_subject,start_date,due_date,source_requirement,source_version,initial_priority) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                        itemId,
                        tenant,
                        projectId,
                        context.subject().issuer(),
                        context.subject().subject(),
                        issuer,
                        subject,
                        startDate,
                        dueDate,
                        (sourceRequirement == null ? null : sourceRequirement.toString()),
                        sourceVersion,
                        priority.name());
                if (sourceRequirement == null)
                    jdbc.update("INSERT INTO work_item_standalone_initial_creations (item_id) VALUES (?)", itemId);
                insertInitialSeverity(context, tenant, projectId, itemId, severity);
                if (assignee != null)
                    jdbc.update(
                            "INSERT INTO work_item_assignment_history VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                            tenant,
                            projectId,
                            itemId,
                            1,
                            null,
                            null,
                            issuer,
                            subject,
                            context.subject().issuer(),
                            context.subject().subject());
                if (startDate != null || dueDate != null || priority != WorkItemPriority.NORMAL) {
                    jdbc.update(
                            "INSERT INTO work_item_plans VALUES (?,?,?,?,?,?)",
                            tenant,
                            projectId,
                            itemId,
                            priority.name(),
                            startDate,
                            dueDate);
                    jdbc.update(
                            "INSERT INTO work_item_plan_history VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                            tenant,
                            projectId,
                            itemId,
                            1,
                            command.title(),
                            WorkItemPriority.NORMAL.name(),
                            null,
                            null,
                            command.title(),
                            priority.name(),
                            startDate,
                            dueDate,
                            context.subject().issuer(),
                            context.subject().subject());
                }
            });
        } catch (DuplicateKeyException duplicate) {
            var matches = jdbc.query(
                    "SELECT p.tenant_id,p.project_id,p.actor_issuer,p.actor_subject,p.assignee_issuer,p.assignee_subject,p.start_date,p.due_date,w.original_title,w.item_type,p.source_requirement,p.source_version,p.initial_priority,(SELECT s.severity FROM work_item_initial_severities s WHERE s.tenant_id=p.tenant_id AND s.project_id=p.project_id AND s.item_id=p.item_id) FROM work_item_initial_plans p JOIN work_items w ON w.id=p.item_id WHERE p.item_id=?"
                            + (sourceRequirement == null
                                    ? " AND EXISTS (SELECT 1 FROM work_item_standalone_initial_creations marker WHERE marker.item_id=p.item_id)"
                                    : ""),
                    (rs, n) -> tenant.equals(rs.getString(1))
                            && projectId.equals(rs.getString(2))
                            && context.subject().issuer().equals(rs.getString(3))
                            && context.subject().subject().equals(rs.getString(4))
                            && Objects.equals(issuer, rs.getString(5))
                            && Objects.equals(subject, rs.getString(6))
                            && Objects.equals(startDate, rs.getObject(7, java.time.LocalDate.class))
                            && Objects.equals(dueDate, rs.getObject(8, java.time.LocalDate.class))
                            && command.title().equals(rs.getString(9))
                            && command.type().name().equals(rs.getString(10))
                            && Objects.equals(
                                    sourceRequirement == null ? null : sourceRequirement.toString(), rs.getString(11))
                            && Objects.equals(sourceVersion, rs.getObject(12, Long.class))
                            && priority.name().equals(rs.getString(13))
                            && Objects.equals(severity == null ? null : severity.name(), rs.getString(14)),
                    itemId);
            if (matches.size() != 1 || !matches.getFirst()) throw new WorkItemConflictException();
        }
        return get(context, project, id);
    }

    @Override
    public WorkItemView create(TrustedRequestContext context, WorkItemId id, CreateWorkItemCommand command) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(command);
        access.requireAccess(context, command.project(), ProjectAction.CREATE_WORK_ITEM);
        if (command.title().length() > 255 || command.title().getBytes(StandardCharsets.UTF_8).length > 1020)
            throw new IllegalArgumentException("title too long");
        try {
            jdbc.update(
                    "INSERT INTO work_items (id,tenant_id,project_id,title,original_title,creator_issuer,creator_subject,item_type,created_at) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                    id.value().toString(),
                    command.project().tenantId().value(),
                    command.project().localId(),
                    command.title(),
                    command.title(),
                    context.subject().issuer(),
                    context.subject().subject(),
                    command.type().name());
        } catch (DuplicateKeyException duplicate) {
            record Existing(
                    boolean same,
                    String currentTitle,
                    WorkItemStatus status,
                    long version,
                    String issuer,
                    String subject,
                    WorkItemType type) {}
            var same = jdbc.query(
                    "SELECT tenant_id,project_id,title,creator_issuer,creator_subject,status,version,assignee_issuer,assignee_subject,item_type,original_title FROM work_items WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND NOT EXISTS (SELECT 1 FROM work_item_initial_plans p WHERE p.item_id=work_items.id) AND NOT EXISTS (SELECT 1 FROM work_item_detail_history h WHERE h.item_id=work_items.id AND h.version=1)",
                    (rs, n) -> new Existing(
                            command.project().tenantId().value().equals(rs.getString(1))
                                    && command.project().localId().equals(rs.getString(2))
                                    && command.title().equals(rs.getString(11))
                                    && context.subject().issuer().equals(rs.getString(4))
                                    && context.subject().subject().equals(rs.getString(5))
                                    && command.type().name().equals(rs.getString(10)),
                            rs.getString(3),
                            WorkItemStatus.valueOf(rs.getString(6)),
                            rs.getLong(7),
                            rs.getString(8),
                            rs.getString(9),
                            WorkItemType.valueOf(rs.getString(10))),
                    id.value().toString(),
                    command.project().tenantId().value(),
                    command.project().localId());
            if (same.size() != 1 || !same.getFirst().same()) throw new WorkItemConflictException();
            return new WorkItemView(
                    id,
                    command.project(),
                    same.getFirst().currentTitle(),
                    same.getFirst().status(),
                    same.getFirst().version(),
                    same.getFirst().issuer(),
                    same.getFirst().subject(),
                    same.getFirst().type());
        }
        return new WorkItemView(
                id, command.project(), command.title(), WorkItemStatus.TODO, 1, null, null, command.type());
    }

    @Override
    public WorkItemView createWithDetails(TrustedRequestContext context, WorkItemId id, CreateWorkItemCommand command, WorkItemDetails initial) {
        return createWithDetails(context,id,command,initial,null);
    }

    @Override
    public WorkItemView createWithDetails(TrustedRequestContext context, WorkItemId id, CreateWorkItemCommand command, WorkItemDetails initial, Severity severity) {
        Objects.requireNonNull(id); Objects.requireNonNull(command); Objects.requireNonNull(initial);
        if (command.type() != WorkItemType.DEFECT) throw new IllegalArgumentException("initial defect details require defect type");
        if (command.title().length() > 255 || command.title().getBytes(StandardCharsets.UTF_8).length > 1020) throw new IllegalArgumentException("title too long");
        var project = command.project();
        access.requireAccess(context, project, ProjectAction.CREATE_WORK_ITEM);
        String tenant=project.tenantId().value(), projectId=project.localId(), itemId=id.value().toString();
        try {
            transactions.executeWithoutResult(tx -> {
                access.requireAccess(context, project, ProjectAction.CREATE_WORK_ITEM);
                jdbc.update("INSERT INTO work_items (id,tenant_id,project_id,title,original_title,creator_issuer,creator_subject,item_type,created_at) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", itemId,tenant,projectId,command.title(),command.title(),context.subject().issuer(),context.subject().subject(),command.type().name());
                jdbc.update("INSERT INTO work_item_details VALUES (?,?,?,?,?,?,?)",tenant,projectId,itemId,initial.description(),initial.reproduction(),initial.expected(),initial.actual());
                jdbc.update("INSERT INTO work_item_detail_history VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",tenant,projectId,itemId,1,"","","","",initial.description(),initial.reproduction(),initial.expected(),initial.actual(),context.subject().issuer(),context.subject().subject());
                insertInitialSeverity(context, tenant, projectId, itemId, severity);
            });
        } catch (DuplicateKeyException duplicate) {
            var rows=jdbc.query("SELECT w.original_title,w.creator_issuer,w.creator_subject,w.item_type,h.new_description,h.new_reproduction,h.new_expected,h.new_actual,w.title,w.status,w.version,w.assignee_issuer,w.assignee_subject,(SELECT s.severity FROM work_item_initial_severities s WHERE s.tenant_id=w.tenant_id AND s.project_id=w.project_id AND s.item_id=w.id) FROM work_items w JOIN work_item_detail_history h ON h.tenant_id=w.tenant_id AND h.project_id=w.project_id AND h.item_id=w.id AND h.version=1 WHERE w.id=? AND BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ?",
                    (rs,n)->new Object[]{rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),new WorkItemDetails(rs.getString(5),rs.getString(6),rs.getString(7),rs.getString(8)),new WorkItemView(id,project,rs.getString(9),WorkItemStatus.valueOf(rs.getString(10)),rs.getLong(11),rs.getString(12),rs.getString(13),command.type()),rs.getString(14)},itemId,tenant,projectId);
            if (rows.size()!=1 || !command.title().equals(rows.getFirst()[0]) || !context.subject().issuer().equals(rows.getFirst()[1]) || !context.subject().subject().equals(rows.getFirst()[2]) || !command.type().name().equals(rows.getFirst()[3]) || !initial.equals(rows.getFirst()[4]) || !Objects.equals(severity==null?null:severity.name(),rows.getFirst()[6])) throw new WorkItemConflictException();
            access.requireAccess(context, project, ProjectAction.CREATE_WORK_ITEM);
            return (WorkItemView) rows.getFirst()[5];
        }
        return new WorkItemView(id,project,command.title(),WorkItemStatus.TODO,1,null,null,command.type());
    }

    private void insertInitialSeverity(TrustedRequestContext actor, String tenant, String project, String item, Severity severity) {
        if (severity == null) return;
        jdbc.update("INSERT INTO work_item_initial_severities VALUES (?,?,?,?)",tenant,project,item,severity.name());
        jdbc.update("INSERT INTO work_item_severity VALUES (?,?,?,?,?)",tenant,project,item,severity.name(),1);
        jdbc.update("INSERT INTO work_item_severity_history VALUES (?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",tenant,project,item,1,null,severity.name(),UUID.randomUUID().toString(),actor.subject().issuer(),actor.subject().subject());
    }

    @Override
    public java.util.Map<UUID, String> titles(TrustedRequestContext context, ProjectRef project, List<UUID> ids) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        Objects.requireNonNull(ids);
        if (ids.size() > 100 || ids.stream().anyMatch(Objects::isNull))
            throw new IllegalArgumentException("invalid work item ids");
        if (ids.isEmpty()) return java.util.Map.of();
        var args = new java.util.ArrayList<Object>();
        args.add(project.tenantId().value());
        args.add(project.localId());
        ids.forEach(id -> args.add(id.toString()));
        var slots = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        var pairs = jdbc.query(
                "SELECT id,title FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id IN ("
                        + slots + ")",
                (rs, n) -> java.util.Map.entry(UUID.fromString(rs.getString(1)), rs.getString(2)),
                args.toArray());
        access.requireAccess(context, project, ProjectAction.VIEW);
        var result = new java.util.HashMap<UUID, String>();
        pairs.forEach(pair -> result.put(pair.getKey(), pair.getValue()));
        return java.util.Map.copyOf(result);
    }

    @Override
    public java.util.Map<UUID, PlannedWorkItemPage.Entry> batchWithPlans(
            TrustedRequestContext context, ProjectRef project, List<UUID> ids) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        Objects.requireNonNull(ids);
        if (ids.size() > 100 || ids.stream().anyMatch(Objects::isNull))
            throw new IllegalArgumentException("invalid work item ids");
        if (ids.isEmpty()) return java.util.Map.of();
        var args = new java.util.ArrayList<Object>();
        args.add(project.tenantId().value());
        args.add(project.localId());
        ids.forEach(id -> args.add(id.toString()));
        var slots = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        var entries = jdbc.query(
                "SELECT w.id,w.title,w.status,w.version,w.assignee_issuer,w.assignee_subject,w.item_type,p.priority,p.start_date,p.due_date FROM work_items w LEFT JOIN work_item_plans p ON BINARY p.tenant_id=BINARY w.tenant_id AND BINARY p.project_id=BINARY w.project_id AND p.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND w.id IN ("
                        + slots + ")",
                (rs, n) -> {
                    try {
                        var id = UUID.fromString(rs.getString(1));
                        var item = new WorkItemView(
                                new WorkItemId(id),
                                project,
                                rs.getString(2),
                                WorkItemStatus.valueOf(rs.getString(3)),
                                rs.getLong(4),
                                rs.getString(5),
                                rs.getString(6),
                                WorkItemType.valueOf(rs.getString(7)));
                        var priority = rs.getString(8) == null
                                ? WorkItemPriority.NORMAL
                                : WorkItemPriority.valueOf(rs.getString(8));
                        return java.util.Map.entry(
                                id,
                                new PlannedWorkItemPage.Entry(
                                        item,
                                        priority,
                                        rs.getObject(9, java.time.LocalDate.class),
                                        rs.getObject(10, java.time.LocalDate.class)));
                    } catch (IllegalArgumentException | NullPointerException invalid) {
                        return null;
                    }
                },
                args.toArray());
        access.requireAccess(context, project, ProjectAction.VIEW);
        var result = new java.util.HashMap<UUID, PlannedWorkItemPage.Entry>();
        for (var entry : entries) if (entry != null) result.put(entry.getKey(), entry.getValue());
        return java.util.Map.copyOf(result);
    }

    @Override
    public List<WorkItemView> list(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query(
                "SELECT id,title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? ORDER BY created_at DESC,id DESC LIMIT 100",
                (rs, n) -> new WorkItemView(
                        new WorkItemId(UUID.fromString(rs.getString(1))),
                        project,
                        rs.getString(2),
                        WorkItemStatus.valueOf(rs.getString(3)),
                        rs.getLong(4),
                        rs.getString(5),
                        rs.getString(6),
                        WorkItemType.valueOf(rs.getString(7))),
                project.tenantId().value(),
                project.localId());
    }

    @Override
    public List<WorkItemStatusCount> statusSummary(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query(
                "SELECT item_type,status,COUNT(*) FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? GROUP BY item_type,status",
                (rs, n) -> new WorkItemStatusCount(
                        WorkItemType.valueOf(rs.getString(1)), WorkItemStatus.valueOf(rs.getString(2)), rs.getLong(3)),
                project.tenantId().value(),
                project.localId());
    }

    @Override
    public List<WorkItemStatusSummaryEntry> statusSummaryV2(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows = jdbc.query(
                "SELECT item_type, CASE WHEN BINARY status IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST','DONE') THEN status ELSE 'UNKNOWN' END AS status_key, COUNT(*) FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? GROUP BY BINARY item_type, BINARY status_key, item_type, status_key",
                (rs, n) -> new WorkItemStatusSummaryEntry(
                        WorkItemType.valueOf(rs.getString(1)), rs.getString(2), rs.getLong(3)),
                project.tenantId().value(),
                project.localId());
        access.requireAccess(context, project, ProjectAction.VIEW);
        return List.copyOf(rows);
    }

    @Override
    public List<DefectSeveritySummary> defectSeveritySummary(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows=jdbc.query(
            "SELECT CASE WHEN s.severity IS NULL THEN 'UNSET' WHEN BINARY s.severity IN ('CRITICAL','MAJOR','NORMAL','MINOR') THEN s.severity ELSE 'UNKNOWN' END AS severity_key, " +
            "SUM(CASE WHEN BINARY w.status IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST') THEN 1 ELSE 0 END), " +
            "SUM(CASE WHEN BINARY w.status=BINARY 'DONE' THEN 1 ELSE 0 END), " +
            "SUM(CASE WHEN w.status IS NULL OR BINARY w.status NOT IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST','DONE') THEN 1 ELSE 0 END) " +
            "FROM work_items w LEFT JOIN work_item_severity s ON BINARY s.tenant_id=BINARY w.tenant_id AND BINARY s.project_id=BINARY w.project_id AND s.item_id=w.id " +
            "WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND BINARY w.item_type=BINARY 'DEFECT' GROUP BY BINARY severity_key, severity_key",
            (rs,n)->new DefectSeveritySummary(rs.getString(1),rs.getLong(2),rs.getLong(3),rs.getLong(4)), project.tenantId().value(),project.localId());
        access.requireAccess(context, project, ProjectAction.VIEW);
        return List.copyOf(rows);
    }

    @Override
    public long unassignedUnfinishedCount(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        Long count=jdbc.queryForObject("SELECT COUNT(*) FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND assignee_issuer IS NULL AND assignee_subject IS NULL AND BINARY status IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST')",Long.class,project.tenantId().value(),project.localId());
        access.requireAccess(context, project, ProjectAction.VIEW);
        return Objects.requireNonNull(count);
    }

    @Override
    public UnknownStatusPage unknownStatusItems(
            TrustedRequestContext context, ProjectRef project, WorkItemType type, UUID after, int limit) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        Objects.requireNonNull(type, "type");
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        var rows = jdbc.query(
                "SELECT id,title,status,version FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY item_type=BINARY ? AND (status IS NULL OR BINARY status NOT IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST','DONE')) AND (? IS NULL OR id>?) ORDER BY id LIMIT ?",
                (rs, n) -> new UnknownStatusPage.Entry(
                        UUID.fromString(rs.getString(1)), rs.getString(2), rs.getString(3), rs.getLong(4)),
                project.tenantId().value(),
                project.localId(),
                type.name(),
                after == null ? null : after.toString(),
                after == null ? null : after.toString(),
                limit + 1);
        access.requireAccess(context, project, ProjectAction.VIEW);
        boolean more = rows.size() > limit;
        var selected = List.copyOf(rows.subList(0, Math.min(limit, rows.size())));
        return new UnknownStatusPage(selected, more ? selected.getLast().id() : null);
    }

    private void authorizeStatusRepair(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        access.requireAccess(context, project, ProjectAction.MANAGE_PROJECT);
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
    }

    private static boolean knownStatus(String status) {
        try {
            WorkItemStatus.valueOf(status);
            return true;
        } catch (IllegalArgumentException | NullPointerException ignored) {
            return false;
        }
    }

    private record RepairRow(String tenant, String project, String item, long expected, UnknownStatusRepair result) {}

    private List<RepairRow> repairByRequest(UUID request) {
        return jdbc.query(
                "SELECT tenant_id,project_id,item_id,expected_version,old_status,new_status,reason,actor_issuer,actor_subject,result_version,created_at FROM work_item_unknown_status_repairs WHERE request_id=? FOR UPDATE",
                (rs, n) -> new RepairRow(
                        rs.getString(1),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getLong(4),
                        new UnknownStatusRepair(
                                request,
                                rs.getString(5),
                                WorkItemStatus.valueOf(rs.getString(6)),
                                rs.getString(7),
                                rs.getString(8),
                                rs.getString(9),
                                rs.getLong(10),
                                rs.getTimestamp(11).toLocalDateTime())),
                request.toString());
    }

    @Override
    public UnknownStatusRepair repairUnknownStatus(
            TrustedRequestContext context,
            ProjectRef project,
            WorkItemId item,
            long expectedVersion,
            String expectedRawStatus,
            WorkItemStatus target,
            String reason,
            UUID requestId) {
        authorizeStatusRepair(context, project);
        Objects.requireNonNull(item);
        Objects.requireNonNull(target);
        Objects.requireNonNull(requestId);
        if (expectedVersion < 1
                || expectedVersion == Long.MAX_VALUE
                || expectedRawStatus == null
                || expectedRawStatus.length() > 32
                || reason == null
                || reason.isBlank()
                || reason.length() > 1000) throw new IllegalArgumentException("invalid repair");
        final String normalized = reason.trim(),
                tenant = project.tenantId().value(),
                pid = project.localId(),
                id = item.value().toString();
        try {
            return transactions.execute(tx -> {
                authorizeStatusRepair(context, project);
                var current = jdbc.query(
                        "SELECT status,version FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                        (rs, n) -> new Object[] {rs.getString(1), rs.getLong(2)},
                        tenant,
                        pid,
                        id);
                if (current.size() != 1) throw new WorkItemConflictException();
                var prior = repairByRequest(requestId);
                if (!prior.isEmpty()) {
                    var row = prior.getFirst();
                    var result = row.result();
                    if (!tenant.equals(row.tenant())
                            || !pid.equals(row.project())
                            || !id.equals(row.item())
                            || expectedVersion != row.expected()
                            || !expectedRawStatus.equals(result.oldStatus())
                            || target != result.newStatus()
                            || !normalized.equals(result.reason())
                            || !context.subject().issuer().equals(result.actorIssuer())
                            || !context.subject().subject().equals(result.actorSubject()))
                        throw new WorkItemConflictException();
                    authorizeStatusRepair(context, project);
                    return result;
                }
                String actual = (String) current.getFirst()[0];
                long version = (long) current.getFirst()[1];
                if (version != expectedVersion || !expectedRawStatus.equals(actual) || knownStatus(actual))
                    throw new WorkItemConflictException();
                if (jdbc.update(
                                "UPDATE work_items SET status=?,version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? AND version=?",
                                target.name(),
                                version + 1,
                                tenant,
                                pid,
                                id,
                                version)
                        != 1) throw new WorkItemConflictException();
                jdbc.update(
                        "INSERT INTO work_item_unknown_status_repairs VALUES (?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                        requestId.toString(),
                        tenant,
                        pid,
                        id,
                        version,
                        actual,
                        target.name(),
                        normalized,
                        context.subject().issuer(),
                        context.subject().subject(),
                        version + 1);
                authorizeStatusRepair(context, project);
                return repairByRequest(requestId).getFirst().result();
            });
        } catch (DuplicateKeyException ignored) {
            throw new WorkItemConflictException();
        }
    }

    @Override
    public UnknownStatusRepairPage unknownStatusRepairHistory(
            TrustedRequestContext context, ProjectRef project, WorkItemId item, Long before, int limit) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        Objects.requireNonNull(item);
        if (limit < 1 || limit > 100 || (before != null && before < 1))
            throw new IllegalArgumentException("invalid history page");
        var rows = jdbc.query(
                "SELECT request_id,old_status,new_status,reason,actor_issuer,actor_subject,result_version,created_at FROM work_item_unknown_status_repairs WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? AND (? IS NULL OR result_version<?) ORDER BY result_version DESC LIMIT ?",
                (rs, n) -> new UnknownStatusRepair(
                        UUID.fromString(rs.getString(1)),
                        rs.getString(2),
                        WorkItemStatus.valueOf(rs.getString(3)),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getString(6),
                        rs.getLong(7),
                        rs.getTimestamp(8).toLocalDateTime()),
                project.tenantId().value(),
                project.localId(),
                item.value().toString(),
                before,
                before,
                limit + 1);
        access.requireAccess(context, project, ProjectAction.VIEW);
        boolean more = rows.size() > limit;
        var selected = List.copyOf(rows.subList(0, Math.min(limit, rows.size())));
        return new UnknownStatusRepairPage(selected, more ? selected.getLast().resultVersion() : null);
    }

    @Override
    public WorkItemPlannedDateSummary plannedDateSummary(
            TrustedRequestContext context, ProjectRef project, java.time.LocalDate asOf) {
        java.util.Objects.requireNonNull(asOf, "asOf");
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows = jdbc.query(
                "SELECT w.item_type, SUM(CASE WHEN BINARY w.status IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST') AND p.due_date<? THEN 1 ELSE 0 END), SUM(CASE WHEN BINARY w.status IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST') AND p.due_date IS NULL THEN 1 ELSE 0 END), SUM(CASE WHEN w.status IS NULL OR BINARY w.status NOT IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST','DONE') THEN 1 ELSE 0 END) FROM work_items w LEFT JOIN work_item_plans p ON BINARY p.tenant_id=BINARY w.tenant_id AND BINARY p.project_id=BINARY w.project_id AND p.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? GROUP BY w.item_type",
                (rs, n) -> new WorkItemPlannedDateSummary.Group(
                        WorkItemType.valueOf(rs.getString(1)), rs.getLong(2), rs.getLong(3), rs.getLong(4)),
                asOf,
                project.tenantId().value(),
                project.localId());
        access.requireAccess(context, project, ProjectAction.VIEW);
        return new WorkItemPlannedDateSummary(asOf, rows);
    }

    @Override
    public WorkItemPage plannedDateItems(
            TrustedRequestContext context,
            ProjectRef project,
            java.time.LocalDate asOf,
            WorkItemType type,
            String category,
            UUID after,
            int limit) {
        var page = plannedDateItemsWithPlans(context, project, asOf, type, category, after, limit);
        return new WorkItemPage(
                page.items().stream().map(PlannedWorkItemPage.Entry::item).toList(), page.nextCursor());
    }

    @Override
    public PlannedWorkItemPage plannedDateItemsWithPlans(
            TrustedRequestContext context,
            ProjectRef project,
            java.time.LocalDate asOf,
            WorkItemType type,
            String category,
            UUID after,
            int limit) {
        java.util.Objects.requireNonNull(asOf, "asOf");
        java.util.Objects.requireNonNull(type, "type");
        if (limit < 1
                || limit > 100
                || category == null
                || !java.util.Set.of("overdue", "unscheduled").contains(category))
            throw new IllegalArgumentException("invalid filter");
        access.requireAccess(context, project, ProjectAction.VIEW);
        String predicate = "overdue".equals(category) ? "p.due_date < ?" : "p.due_date IS NULL";
        var args = new java.util.ArrayList<Object>();
        args.add(project.tenantId().value());
        args.add(project.localId());
        args.add(type.name());
        if ("overdue".equals(category)) args.add(asOf);
        if (after != null) args.add(after.toString());
        args.add(limit + 1);
        var rows = jdbc.query(
                "SELECT w.id,w.title,w.status,w.version,w.assignee_issuer,w.assignee_subject,w.item_type,COALESCE(p.priority,'NORMAL'),p.start_date,p.due_date FROM work_items w LEFT JOIN work_item_plans p ON BINARY p.tenant_id=BINARY w.tenant_id AND BINARY p.project_id=BINARY w.project_id AND p.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND w.item_type=? AND BINARY w.status IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST') AND "
                        + predicate + (after == null ? "" : " AND w.id>?") + " ORDER BY w.id LIMIT ?",
                (rs, n) -> new PlannedWorkItemPage.Entry(
                        new WorkItemView(
                                new WorkItemId(UUID.fromString(rs.getString(1))),
                                project,
                                rs.getString(2),
                                WorkItemStatus.valueOf(rs.getString(3)),
                                rs.getLong(4),
                                rs.getString(5),
                                rs.getString(6),
                                WorkItemType.valueOf(rs.getString(7))),
                        WorkItemPriority.valueOf(rs.getString(8)),
                        rs.getObject(9, java.time.LocalDate.class),
                        rs.getObject(10, java.time.LocalDate.class)),
                args.toArray());
        access.requireAccess(context, project, ProjectAction.VIEW);
        var selected = rows.subList(0, Math.min(limit, rows.size()));
        return new PlannedWorkItemPage(
                selected, rows.size() > limit ? selected.getLast().item().id().value() : null);
    }

    @Override
    public WorkItemPage workItemPage(
            TrustedRequestContext context, ProjectRef project, WorkItemType type, UUID before, int limit) {
        return searchWorkItems(context, project, new WorkItemFilter(type, null, null, null, null), before, limit);
    }

    @Override
    public WorkItemPage searchWorkItems(
            TrustedRequestContext context, ProjectRef project, WorkItemFilter criteria, UUID before, int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        access.requireAccess(context, project, ProjectAction.VIEW);
        Objects.requireNonNull(criteria);
        String tenant = project.tenantId().value(), projectId = project.localId();
        var args = new java.util.ArrayList<Object>();
        args.add(tenant);
        args.add(projectId);
        var filter = new StringBuilder();
        if (criteria.type() != null) {
            filter.append(" AND item_type=?");
            args.add(criteria.type().name());
        }
        if (criteria.status() != null) {
            filter.append(" AND BINARY status=BINARY ?");
            args.add(criteria.status().name());
        }
        if (criteria.unfinished())
            filter.append(" AND BINARY status IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST')");
        if (criteria.unassigned()) filter.append(" AND assignee_issuer IS NULL AND assignee_subject IS NULL");
        if (criteria.assigneeIssuer() != null) {
            filter.append(" AND BINARY assignee_issuer=BINARY ? AND BINARY assignee_subject=BINARY ?");
            args.add(criteria.assigneeIssuer());
            args.add(criteria.assigneeSubject());
        }
        if (criteria.keyword() != null) {
            filter.append(
                    " AND (title LIKE ? ESCAPE '!' OR UPPER(CONCAT(IF(item_type='DEFECT','BUG-','TASK-'),LPAD(CAST(public_number AS CHAR),GREATEST(5,CHAR_LENGTH(CAST(public_number AS CHAR))),'0'))) LIKE UPPER(?) ESCAPE '!' OR ((?='' OR BINARY item_type=BINARY ?) AND CAST(public_number AS CHAR) LIKE ? ESCAPE '!'))");
            var keyword = "%"
                    + criteria.keyword().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            args.add(keyword);
            var raw = criteria.keyword();
            var match =
                    java.util.regex.Pattern.compile("(?i)^(TASK|BUG)-([0-9]+)$").matcher(raw);
            boolean typed=match.matches();
            var digits = typed ? match.group(2).replaceFirst("^0+(?!$)", "") : raw.matches("[0-9]+") ? raw.replaceFirst("^0+(?!$)", "") : null;
            var type=typed ? match.group(1).equalsIgnoreCase("BUG") ? "DEFECT" : "TASK" : "";
            args.add(digits==null?keyword:"!!");args.add(type);args.add(type);args.add(digits==null?"!!":"%"+digits+"%");
        }
        if (criteria.iterationId() != null) {
            filter.append(
                    " AND EXISTS (SELECT 1 FROM work_item_iteration_heads iter WHERE iter.tenant_id=work_items.tenant_id AND iter.project_id=work_items.project_id AND iter.item_id=work_items.id AND iter.target_id=?)");
            args.add(criteria.iterationId().toString());
        }
        if (criteria.priority() != null) {
            filter.append(
                    " AND COALESCE((SELECT p.priority FROM work_item_plans p WHERE BINARY p.tenant_id=BINARY work_items.tenant_id AND BINARY p.project_id=BINARY work_items.project_id AND p.item_id=work_items.id),'NORMAL')=?");
            args.add(criteria.priority().name());
        }
        if (criteria.severity() != null) {
            filter.append(" AND item_type='DEFECT' AND ");
            if (criteria.severity().equals("UNSET")) filter.append("NOT ");
            filter.append("EXISTS (SELECT 1 FROM work_item_severity s WHERE BINARY s.tenant_id=BINARY work_items.tenant_id AND BINARY s.project_id=BINARY work_items.project_id AND s.item_id=work_items.id AND ");
            if (criteria.severity().equals("UNSET")) filter.append("s.severity IS NOT NULL)");
            else { filter.append("BINARY s.severity=BINARY ?)"); args.add(criteria.severity()); }
        }
        if (criteria.customFieldId() != null && criteria.customFieldEmpty()) {
            filter.append(" AND EXISTS (SELECT 1 FROM work_item_custom_fields cf WHERE BINARY cf.tenant_id=BINARY work_items.tenant_id AND BINARY cf.project_id=BINARY work_items.project_id AND cf.id=?) AND NOT EXISTS (SELECT 1 FROM work_item_custom_values cv WHERE BINARY cv.tenant_id=BINARY work_items.tenant_id AND BINARY cv.project_id=BINARY work_items.project_id AND cv.item_id=work_items.id AND cv.field_id=? AND cv.value IS NOT NULL)");
            args.add(criteria.customFieldId().toString());args.add(criteria.customFieldId().toString());
        } else if (criteria.customFieldId() != null) {
            filter.append(" AND EXISTS (SELECT 1 FROM work_item_custom_values cv JOIN work_item_custom_fields cf ON BINARY cf.tenant_id=BINARY cv.tenant_id AND BINARY cf.project_id=BINARY cv.project_id AND cf.id=cv.field_id WHERE BINARY cv.tenant_id=BINARY work_items.tenant_id AND BINARY cv.project_id=BINARY work_items.project_id AND cv.item_id=work_items.id AND cv.field_id=? AND (CASE WHEN cf.field_type='TEXT' THEN LOCATE(BINARY ?,BINARY cv.value)>0 WHEN cf.field_type='NUMBER' THEN CASE WHEN REGEXP_LIKE(?, '^-?[0-9]{1,12}([.][0-9]{1,4})?$', 'c') AND REGEXP_LIKE(cv.value, '^-?[0-9]{1,12}([.][0-9]{1,4})?$', 'c') THEN CAST(cv.value AS DECIMAL(16,4))=CAST(? AS DECIMAL(16,4)) ELSE FALSE END ELSE BINARY cv.value=BINARY ? END))");
            args.add(criteria.customFieldId().toString());args.add(criteria.customFieldValue());args.add(criteria.customFieldValue());args.add(criteria.customFieldValue());args.add(criteria.customFieldValue());
        }
        if (criteria.dueFrom() != null || criteria.dueTo() != null) {
            filter.append(
                    " AND EXISTS (SELECT 1 FROM work_item_plans p WHERE BINARY p.tenant_id=BINARY work_items.tenant_id AND BINARY p.project_id=BINARY work_items.project_id AND p.item_id=work_items.id");
            if (criteria.dueFrom() != null) {
                filter.append(" AND p.due_date>=?");
                args.add(criteria.dueFrom());
            }
            if (criteria.dueTo() != null) {
                filter.append(" AND p.due_date<=?");
                args.add(criteria.dueTo());
            }
            filter.append(")");
        }
        if (before != null) {
            var anchorArgs = new java.util.ArrayList<Object>(args);
            anchorArgs.add(before.toString());
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?"
                            + filter + " AND id=?",
                    Integer.class,
                    anchorArgs.toArray());
            if (count == null || count != 1) throw new IllegalArgumentException("invalid cursor");
        }
        String position = "";
        if (before != null) {
            position =
                    " AND (created_at,id) < (SELECT created_at,id FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?)";
            args.add(tenant);
            args.add(projectId);
            args.add(before.toString());
        }
        args.add(limit + 1);
        var rows = jdbc.query(
                "SELECT id,title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?"
                        + filter + position + " ORDER BY created_at DESC,id DESC LIMIT ?",
                (rs, n) -> new WorkItemView(
                        new WorkItemId(UUID.fromString(rs.getString(1))),
                        project,
                        rs.getString(2),
                        WorkItemStatus.valueOf(rs.getString(3)),
                        rs.getLong(4),
                        rs.getString(5),
                        rs.getString(6),
                        WorkItemType.valueOf(rs.getString(7))),
                args.toArray());
        access.requireAccess(context, project, ProjectAction.VIEW);
        var selected = rows.subList(0, Math.min(limit, rows.size()));
        return new WorkItemPage(
                selected, rows.size() > limit ? selected.getLast().id().value() : null);
    }

    @Override
    public PlannedWorkItemPage searchWorkItemsWithPlans(
            TrustedRequestContext context, ProjectRef project, WorkItemFilter filter, UUID before, int limit) {
        var page = searchWorkItems(context, project, filter, before, limit);
        if (page.items().isEmpty()) return new PlannedWorkItemPage(List.of(), page.nextCursor());
        var args = new java.util.ArrayList<Object>();
        args.add(project.tenantId().value());
        args.add(project.localId());
        page.items().forEach(item -> args.add(item.id().value().toString()));
        var slots = String.join(",", java.util.Collections.nCopies(page.items().size(), "?"));
        var plans = jdbc.query(
                "SELECT item_id,priority,start_date,due_date FROM work_item_plans WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id IN ("
                        + slots + ")",
                (rs, n) -> java.util.Map.entry(UUID.fromString(rs.getString(1)), new Object[] {
                    WorkItemPriority.valueOf(rs.getString(2)),
                    rs.getObject(3, java.time.LocalDate.class),
                    rs.getObject(4, java.time.LocalDate.class)
                }),
                args.toArray());
        var byId = new java.util.HashMap<UUID, Object[]>();
        plans.forEach(entry -> byId.put(entry.getKey(), entry.getValue()));
        var severities = new java.util.HashMap<UUID, Severity>();
        jdbc.query("SELECT item_id,severity FROM work_item_severity WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND severity IS NOT NULL AND item_id IN (" + slots + ")", rs -> { severities.put(UUID.fromString(rs.getString(1)), Severity.valueOf(rs.getString(2))); }, args.toArray());
        access.requireAccess(context, project, ProjectAction.VIEW);
        return new PlannedWorkItemPage(
                page.items().stream()
                        .map(item -> {
                            var plan = byId.get(item.id().value());
                            return new PlannedWorkItemPage.Entry(
                                    item,
                                    plan == null ? WorkItemPriority.NORMAL : (WorkItemPriority) plan[0],
                                    plan == null ? null : (java.time.LocalDate) plan[1],
                                    plan == null ? null : (java.time.LocalDate) plan[2], severities.get(item.id().value()));
                        })
                        .toList(),
                page.nextCursor());
    }

    @Override
    public WorkItemPage unfinishedPersonalWork(
            TrustedRequestContext context, ProjectRef project, UUID before, int limit) {
        var result = unfinishedPersonalWorkWithPlans(context, project, before, limit);
        return new WorkItemPage(
                result.items().stream().map(PersonalWorkPage.Entry::item).toList(), result.nextCursor());
    }

    @Override
    public PersonalWorkPage unfinishedPersonalWorkWithPlans(
            TrustedRequestContext context, ProjectRef project, UUID before, int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        access.requireAccess(context, project, ProjectAction.VIEW);
        var actor = context.subject();
        if (!actor.issuer().equals(actor.issuer().strip())
                || !actor.subject().equals(actor.subject().strip()))
            throw new SecurityException("identity cannot be normalized for filtering");
        var tenant = project.tenantId().value();
        var projectId = project.localId();
        var args = new java.util.ArrayList<Object>();
        args.add(tenant);
        args.add(projectId);
        args.add(actor.issuer());
        args.add(actor.subject());
        String position = "";
        if (before != null) {
            Integer found = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY assignee_issuer=BINARY ? AND BINARY assignee_subject=BINARY ? AND id=?",
                    Integer.class,
                    tenant,
                    projectId,
                    actor.issuer(),
                    actor.subject(),
                    before.toString());
            if (found == null || found != 1) throw new IllegalArgumentException("invalid cursor");
            position =
                    " AND (w.created_at,w.id) < (SELECT created_at,id FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?)";
            args.add(tenant);
            args.add(projectId);
            args.add(before.toString());
        }
        args.add(limit + 1);
        var rows = jdbc.query(
                "SELECT w.id,w.title,w.status,w.version,w.assignee_issuer,w.assignee_subject,w.item_type,p.priority,p.due_date,CASE WHEN w.status='BLOCKED' THEN (SELECT h.reason FROM work_item_history h WHERE h.tenant_id=w.tenant_id AND h.project_id=w.project_id AND h.item_id=w.id AND h.new_status='BLOCKED' ORDER BY h.version DESC LIMIT 1) ELSE NULL END,iter.target_id,s.severity FROM work_items w LEFT JOIN work_item_severity s ON s.tenant_id=w.tenant_id AND s.project_id=w.project_id AND s.item_id=w.id LEFT JOIN work_item_iteration_heads iter ON iter.tenant_id=w.tenant_id AND iter.project_id=w.project_id AND iter.item_id=w.id LEFT JOIN work_item_plans p ON p.tenant_id=w.tenant_id AND p.project_id=w.project_id AND p.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND BINARY w.assignee_issuer=BINARY ? AND BINARY w.assignee_subject=BINARY ? AND w.status<>'DONE'"
                        + position + " ORDER BY w.created_at DESC,w.id DESC LIMIT ?",
                (rs, n) -> new PersonalWorkPage.Entry(
                        new WorkItemView(
                                new WorkItemId(UUID.fromString(rs.getString(1))),
                                project,
                                rs.getString(2),
                                WorkItemStatus.valueOf(rs.getString(3)),
                                rs.getLong(4),
                                rs.getString(5),
                                rs.getString(6),
                                WorkItemType.valueOf(rs.getString(7))),
                        rs.getString(8) == null ? WorkItemPriority.NORMAL : WorkItemPriority.valueOf(rs.getString(8)),
                        rs.getObject(9, java.time.LocalDate.class),
                        rs.getString(10),
                        rs.getString(11) == null ? null : UUID.fromString(rs.getString(11)), personalSeverity(rs.getString(12)), personalSeverityAvailable(rs.getString(12))),
                args.toArray());
        var selected = rows.subList(0, Math.min(limit, rows.size()));
        return new PersonalWorkPage(
                selected, rows.size() > limit ? selected.getLast().item().id().value() : null);
    }

    private static Severity personalSeverity(String value) {
        if (value == null) return null;
        try { return Severity.valueOf(value); } catch (IllegalArgumentException invalid) { return null; }
    }
    private static boolean personalSeverityAvailable(String value) { return value == null || personalSeverity(value) != null; }

    @Override
    public PersonalProjectHints personalProjectHints(TrustedRequestContext context, List<ProjectRef> candidates) {
        Objects.requireNonNull(context); Objects.requireNonNull(candidates);
        if (!context.subject().active()) throw new SecurityException("inactive subject");
        if (candidates.size() > 200 || candidates.stream().anyMatch(p -> p == null || !p.tenantId().equals(context.tenantId()))
                || new java.util.HashSet<>(candidates).size() != candidates.size()) throw new IllegalArgumentException("invalid project candidates");
        var subject=context.subject();
        if (!subject.issuer().equals(subject.issuer().strip()) || !subject.subject().equals(subject.subject().strip())) throw new SecurityException("identity cannot be normalized for filtering");
        if (candidates.isEmpty()) return new PersonalProjectHints(java.util.Set.of());
        // Check every candidate before querying so an empty result cannot reveal whether
        // an unauthorized project has an assignment for this subject.
        access.requireAccessAll(context,candidates,ProjectAction.VIEW);
        var byId=new java.util.HashMap<String,ProjectRef>();for(var project:candidates)byId.put(project.localId(),project);
        var args=new java.util.ArrayList<Object>();args.add(context.tenantId().value());args.add(subject.issuer());args.add(subject.subject());
        candidates.forEach(project -> args.add(project.localId()));
        var placeholders=String.join(",",java.util.Collections.nCopies(candidates.size(),"?"));
        var ids=jdbc.queryForList("SELECT DISTINCT project_id FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY assignee_issuer=BINARY ? AND BINARY assignee_subject=BINARY ? AND BINARY project_id IN ("+placeholders+")",String.class,args.toArray());
        var found=new java.util.HashSet<ProjectRef>();
        for(var id:ids) {var project=byId.get(id);if(project==null)throw new IllegalStateException("unexpected project hint");access.requireAccess(context,project,ProjectAction.VIEW);found.add(project);}
        return new PersonalProjectHints(found);
    }

    @Override
    public PersonalWorkPage personalWorkPage(
            TrustedRequestContext context, ProjectRef project, UUID before, int limit) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        var actor = context.subject();
        if (!actor.issuer().equals(actor.issuer().strip())
                || !actor.subject().equals(actor.subject().strip()))
            throw new SecurityException("identity cannot be normalized for filtering");
        var args = new java.util.ArrayList<Object>();
        args.add(project.tenantId().value());
        args.add(project.localId());
        args.add(actor.issuer());
        args.add(actor.subject());
        String position = "";
        if (before != null) {
            Integer found = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY assignee_issuer=BINARY ? AND BINARY assignee_subject=BINARY ? AND id=?",
                    Integer.class,
                    project.tenantId().value(),
                    project.localId(),
                    actor.issuer(),
                    actor.subject(),
                    before.toString());
            if (found == null || found != 1) throw new IllegalArgumentException("invalid cursor");
            position =
                    " AND (w.created_at,w.id) < (SELECT created_at,id FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?)";
            args.add(project.tenantId().value());
            args.add(project.localId());
            args.add(before.toString());
        }
        args.add(limit + 1);
        var rows = jdbc.query(
                "SELECT w.id,w.title,w.status,w.version,w.assignee_issuer,w.assignee_subject,w.item_type,p.priority,p.due_date,CASE WHEN w.status='BLOCKED' THEN (SELECT h.reason FROM work_item_history h WHERE h.tenant_id=w.tenant_id AND h.project_id=w.project_id AND h.item_id=w.id AND h.new_status='BLOCKED' ORDER BY h.version DESC LIMIT 1) ELSE NULL END,iter.target_id,s.severity FROM work_items w LEFT JOIN work_item_severity s ON s.tenant_id=w.tenant_id AND s.project_id=w.project_id AND s.item_id=w.id LEFT JOIN work_item_iteration_heads iter ON iter.tenant_id=w.tenant_id AND iter.project_id=w.project_id AND iter.item_id=w.id LEFT JOIN work_item_plans p ON p.tenant_id=w.tenant_id AND p.project_id=w.project_id AND p.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND BINARY w.assignee_issuer=BINARY ? AND BINARY w.assignee_subject=BINARY ?"
                        + position + " ORDER BY w.created_at DESC,w.id DESC LIMIT ?",
                (rs, n) -> new PersonalWorkPage.Entry(
                        new WorkItemView(
                                new WorkItemId(UUID.fromString(rs.getString(1))),
                                project,
                                rs.getString(2),
                                WorkItemStatus.valueOf(rs.getString(3)),
                                rs.getLong(4),
                                rs.getString(5),
                                rs.getString(6),
                                WorkItemType.valueOf(rs.getString(7))),
                        rs.getString(8) == null ? WorkItemPriority.NORMAL : WorkItemPriority.valueOf(rs.getString(8)),
                        rs.getObject(9, java.time.LocalDate.class),
                        rs.getString(10),
                        rs.getString(11) == null ? null : UUID.fromString(rs.getString(11)), personalSeverity(rs.getString(12)), personalSeverityAvailable(rs.getString(12))),
                args.toArray());
        var selected = rows.subList(0, Math.min(limit, rows.size()));
        return new PersonalWorkPage(
                selected, rows.size() > limit ? selected.getLast().item().id().value() : null);
    }

    @Override
    public PersonalWorkPage searchPersonalWork(TrustedRequestContext context, ProjectRef project, String keyword, UUID before, int limit) {
        if (keyword == null || keyword.isBlank()) throw new IllegalArgumentException("keyword required");
        var actor=context.subject();
        if (!actor.issuer().equals(actor.issuer().strip()) || !actor.subject().equals(actor.subject().strip()))
            throw new SecurityException("identity cannot be normalized for filtering");
        var page=searchWorkItems(context,project,new WorkItemFilter(null,null,actor.issuer(),actor.subject(),keyword),before,limit);
        if(page.items().isEmpty()) return new PersonalWorkPage(List.of(),page.nextCursor());
        var args=new java.util.ArrayList<Object>();args.add(project.tenantId().value());args.add(project.localId());args.add(actor.issuer());args.add(actor.subject());
        page.items().forEach(item->args.add(item.id().value().toString()));
        var slots=String.join(",",java.util.Collections.nCopies(page.items().size(),"?"));
        var details=new java.util.HashMap<UUID,PersonalWorkPage.Entry>();
        jdbc.query("SELECT w.id,w.title,w.status,w.version,w.assignee_issuer,w.assignee_subject,w.item_type,p.priority,p.due_date,CASE WHEN w.status='BLOCKED' THEN (SELECT h.reason FROM work_item_history h WHERE h.tenant_id=w.tenant_id AND h.project_id=w.project_id AND h.item_id=w.id AND h.new_status='BLOCKED' ORDER BY h.version DESC LIMIT 1) ELSE NULL END,iter.target_id,s.severity FROM work_items w LEFT JOIN work_item_severity s ON s.tenant_id=w.tenant_id AND s.project_id=w.project_id AND s.item_id=w.id LEFT JOIN work_item_iteration_heads iter ON iter.tenant_id=w.tenant_id AND iter.project_id=w.project_id AND iter.item_id=w.id LEFT JOIN work_item_plans p ON p.tenant_id=w.tenant_id AND p.project_id=w.project_id AND p.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND BINARY w.assignee_issuer=BINARY ? AND BINARY w.assignee_subject=BINARY ? AND w.id IN ("+slots+")",rs->{
            var id=UUID.fromString(rs.getString(1));var item=new WorkItemView(new WorkItemId(id),project,rs.getString(2),WorkItemStatus.valueOf(rs.getString(3)),rs.getLong(4),rs.getString(5),rs.getString(6),WorkItemType.valueOf(rs.getString(7)));
            details.put(id,new PersonalWorkPage.Entry(item,rs.getString(8)==null?WorkItemPriority.NORMAL:WorkItemPriority.valueOf(rs.getString(8)),rs.getObject(9,java.time.LocalDate.class),rs.getString(10),rs.getString(11)==null?null:UUID.fromString(rs.getString(11)),personalSeverity(rs.getString(12)),personalSeverityAvailable(rs.getString(12))));
        },args.toArray());
        access.requireAccess(context,project,ProjectAction.VIEW);
        return new PersonalWorkPage(page.items().stream().map(item->details.get(item.id().value())).filter(java.util.Objects::nonNull).toList(),page.nextCursor());
    }

    @Override
    public WorkItemView get(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows = jdbc.query(
                "SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                (rs, n) -> new WorkItemView(
                        id,
                        project,
                        rs.getString(1),
                        WorkItemStatus.valueOf(rs.getString(2)),
                        rs.getLong(3),
                        rs.getString(4),
                        rs.getString(5),
                        WorkItemType.valueOf(rs.getString(6))),
                project.tenantId().value(),
                project.localId(),
                id.value().toString());
        return rows.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("work item not found"));
    }

    @Override
    public long publicNumber(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows = jdbc.query(
                "SELECT public_number FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                (rs, n) -> rs.getLong(1),
                project.tenantId().value(),
                project.localId(),
                id.value().toString());
        if (rows.size() != 1) throw new IllegalArgumentException("work item not found");
        access.requireAccess(context, project, ProjectAction.VIEW);
        return rows.getFirst();
    }

    @Override
    public java.util.Map<UUID, Long> publicNumbers(TrustedRequestContext context, ProjectRef project, List<UUID> ids) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        Objects.requireNonNull(ids);
        if (ids.size() > 100 || ids.stream().anyMatch(Objects::isNull))
            throw new IllegalArgumentException("invalid ids");
        if (ids.isEmpty()) return java.util.Map.of();
        var args = new java.util.ArrayList<Object>();
        args.add(project.tenantId().value());
        args.add(project.localId());
        ids.forEach(id -> args.add(id.toString()));
        var slots = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        var rows = jdbc.query(
                "SELECT id,public_number FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id IN ("
                        + slots + ")",
                (r, n) -> java.util.Map.entry(UUID.fromString(r.getString(1)), r.getLong(2)),
                args.toArray());
        access.requireAccess(context, project, ProjectAction.VIEW);
        var result = new java.util.HashMap<UUID, Long>();
        rows.forEach(e -> result.put(e.getKey(), e.getValue()));
        return java.util.Map.copyOf(result);
    }

    @Override
    public WorkItemId findByPublicNumber(TrustedRequestContext context, ProjectRef project, long number) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        if (number < 1) throw new IllegalArgumentException("invalid work item number");
        var rows = jdbc.query(
                "SELECT id FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND public_number=?",
                (rs, n) -> new WorkItemId(UUID.fromString(rs.getString(1))),
                project.tenantId().value(),
                project.localId(),
                number);
        if (rows.size() != 1) throw new IllegalArgumentException("work item not found");
        access.requireAccess(context, project, ProjectAction.VIEW);
        return rows.getFirst();
    }

    @Override
    public WorkItemView transition(
            TrustedRequestContext context,
            ProjectRef project,
            WorkItemId id,
            long expectedVersion,
            WorkItemStatus next) {
        return transition(context, project, id, expectedVersion, next, null);
    }

    @Override
    public WorkItemView transition(
            TrustedRequestContext context,
            ProjectRef project,
            WorkItemId id,
            long expectedVersion,
            WorkItemStatus next,
            String reason) {
        return transition(context, project, id, expectedVersion, next, reason, null);
    }

    @Override
    public WorkItemView transition(
            TrustedRequestContext context,
            ProjectRef project,
            WorkItemId id,
            long expectedVersion,
            WorkItemStatus next,
            String reason,
            UUID requestId) {
        Objects.requireNonNull(next);
        Objects.requireNonNull(id);
        if (expectedVersion < 1) throw new IllegalArgumentException("invalid version");
        if (reason != null && reason.strip().length() > 1000) throw new IllegalArgumentException("reason too long");
        requireStatusAccess(context, project, next == WorkItemStatus.IN_PROGRESS);
        try {
            return transactions.execute(tx -> {
                var rows = jdbc.query(
                        "SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                        (rs, n) -> new WorkItemView(
                                id,
                                project,
                                rs.getString(1),
                                WorkItemStatus.valueOf(rs.getString(2)),
                                rs.getLong(3),
                                rs.getString(4),
                                rs.getString(5),
                                WorkItemType.valueOf(rs.getString(6))),
                        project.tenantId().value(),
                        project.localId(),
                        id.value().toString());
                if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
                var previous = rows.getFirst();
                String normalizedReason = reason == null || reason.isBlank() ? null : reason.strip();
                if (requestId != null) {
                    var prior = jdbc.query(
                            "SELECT tenant_id,project_id,item_id,actor_issuer,actor_subject,expected_version,target_status,reason,result_title,result_version,result_assignee_issuer,result_assignee_subject,result_type FROM work_item_status_requests WHERE request_id=?",
                            (rs, n) -> {
                                if (!project.tenantId().value().equals(rs.getString(1))
                                        || !project.localId().equals(rs.getString(2))
                                        || !id.value().toString().equals(rs.getString(3))
                                        || !context.subject().issuer().equals(rs.getString(4))
                                        || !context.subject().subject().equals(rs.getString(5))
                                        || expectedVersion != rs.getLong(6)
                                        || !next.name().equals(rs.getString(7))
                                        || !Objects.equals(normalizedReason, rs.getString(8)))
                                    throw new WorkItemConflictException();
                                return new WorkItemView(
                                        id,
                                        project,
                                        rs.getString(9),
                                        next,
                                        rs.getLong(10),
                                        rs.getString(11),
                                        rs.getString(12),
                                        WorkItemType.valueOf(rs.getString(13)));
                            },
                            requestId.toString());
                    if (!prior.isEmpty()) {
                        var result = prior.getFirst();
                        Integer reopened = jdbc.queryForObject("SELECT COUNT(*) FROM work_item_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? AND version=? AND BINARY old_status=BINARY 'DONE' AND BINARY new_status=BINARY 'IN_PROGRESS' AND BINARY actor_issuer=BINARY ? AND BINARY actor_subject=BINARY ?",Integer.class,project.tenantId().value(),project.localId(),id.value().toString(),result.version(),context.subject().issuer(),context.subject().subject());
                        requireStatusAccess(context,project,result.type()==WorkItemType.DEFECT && result.status()==WorkItemStatus.IN_PROGRESS && reopened!=null && reopened==1);
                        return prior.getFirst();
                    }
                }
                boolean ownDefectReopen = previous.type()==WorkItemType.DEFECT && previous.status()==WorkItemStatus.DONE && next==WorkItemStatus.IN_PROGRESS && Objects.equals(previous.assigneeIssuer(),context.subject().issuer()) && Objects.equals(previous.assigneeSubject(),context.subject().subject());
                requireStatusAccess(context,project,ownDefectReopen);
                if (previous.version() != expectedVersion) throw new WorkItemConflictException();
                if (!previous.status().canMoveTo(next)) throw new IllegalArgumentException("invalid transition");
                if (next == WorkItemStatus.READY_FOR_TEST
                        || (previous.type() == WorkItemType.DEFECT && next == WorkItemStatus.DONE))
                    throw new IllegalArgumentException("use defect verification workflow");
                WorkItemWorkflowConfiguration.requireTransition(
                        jdbc, project, previous.type(), previous.status(), next);
                boolean needsReason =
                        next == WorkItemStatus.BLOCKED || previous.status() == WorkItemStatus.READY_FOR_TEST;
                boolean mayExplainResume =
                        next == WorkItemStatus.IN_PROGRESS && (previous.status() == WorkItemStatus.BLOCKED
                                || previous.type() == WorkItemType.DEFECT && previous.status() == WorkItemStatus.DONE);
                if (needsReason && (reason == null || reason.isBlank()))
                    throw new IllegalArgumentException("reason required");
                if (!needsReason && !mayExplainResume && reason != null && !reason.isBlank())
                    throw new IllegalArgumentException("unexpected reason");
                String recordedReason = normalizedReason;
                requireStatusAccess(context,project,ownDefectReopen);
                long version = Math.addExact(expectedVersion, 1);
                boolean returningFromVerification = previous.status() == WorkItemStatus.READY_FOR_TEST;
                boolean reopeningDefect = previous.type() == WorkItemType.DEFECT && previous.status() == WorkItemStatus.DONE && next == WorkItemStatus.IN_PROGRESS;
                var developer = returningFromVerification ? originalDeveloper(project,id) : reopeningDefect ? reopenedDefectHandler(project,id,previous) : null;
                boolean changesHandler = returningFromVerification || reopeningDefect;
                String nextIssuer = changesHandler ? (developer == null ? null : developer.issuer()) : previous.assigneeIssuer();
                String nextSubject = changesHandler ? (developer == null ? null : developer.subject()) : previous.assigneeSubject();
                int changed = jdbc.update(
                        "UPDATE work_items SET status=?,assignee_issuer=?,assignee_subject=?,version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? AND version=?",
                        next.name(),
                        nextIssuer,
                        nextSubject,
                        version,
                        project.tenantId().value(),
                        project.localId(),
                        id.value().toString(),
                        expectedVersion);
                if (changed != 1) throw new WorkItemConflictException();
                if (!Objects.equals(previous.assigneeIssuer(), nextIssuer)
                        || !Objects.equals(previous.assigneeSubject(), nextSubject))
                    saveAssignmentHistory(
                            context,
                            project,
                            id,
                            version,
                            previous.assigneeIssuer(),
                            previous.assigneeSubject(),
                            nextIssuer,
                            nextSubject);
                jdbc.update(
                        "INSERT INTO work_item_history (tenant_id,project_id,item_id,version,old_status,new_status,actor_issuer,actor_subject,occurred_at,reason) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6),?)",
                        project.tenantId().value(),
                        project.localId(),
                        id.value().toString(),
                        version,
                        previous.status().name(),
                        next.name(),
                        context.subject().issuer(),
                        context.subject().subject(),
                        recordedReason);
                if (requestId != null)
                    jdbc.update(
                            "INSERT INTO work_item_status_requests (request_id,tenant_id,project_id,item_id,actor_issuer,actor_subject,expected_version,target_status,reason,result_title,result_version,result_assignee_issuer,result_assignee_subject,result_type,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                            requestId.toString(),
                            project.tenantId().value(),
                            project.localId(),
                            id.value().toString(),
                            context.subject().issuer(),
                            context.subject().subject(),
                            expectedVersion,
                            next.name(),
                            recordedReason,
                            previous.title(),
                            version,
                            nextIssuer,
                            nextSubject,
                            previous.type().name());
                return new WorkItemView(
                        id, project, previous.title(), next, version, nextIssuer, nextSubject, previous.type());
            });
        } catch (DuplicateKeyException duplicate) {
            throw new WorkItemConflictException();
        }
    }

    @Override
    public WorkItemView submitDefectForVerification(
            TrustedRequestContext context,
            ProjectRef project,
            WorkItemId id,
            long expectedVersion,
            SubjectRef reviewer) {
        Objects.requireNonNull(project);
        Objects.requireNonNull(id);
        Objects.requireNonNull(reviewer);
        if (expectedVersion < 1
                || !reviewer.active()
                || reviewer.issuer().length() > 255
                || reviewer.subject().length() > 255) throw new IllegalArgumentException("invalid reviewer");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        if (!eligibility.canPerform(reviewer, project, ProjectAction.VERIFY_DEFECT))
            throw new IllegalArgumentException("reviewer unavailable");
        return transactions.execute(tx -> {
            var rows = jdbc.query(
                    "SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs, n) -> new WorkItemView(
                            id,
                            project,
                            rs.getString(1),
                            WorkItemStatus.valueOf(rs.getString(2)),
                            rs.getLong(3),
                            rs.getString(4),
                            rs.getString(5),
                            WorkItemType.valueOf(rs.getString(6))),
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var old = rows.getFirst();
            if (old.version() != expectedVersion) throw new WorkItemConflictException();
            if (old.type() != WorkItemType.DEFECT || old.status() != WorkItemStatus.IN_PROGRESS)
                throw new IllegalArgumentException("defect not in progress");
            WorkItemWorkflowConfiguration.requireTransition(
                    jdbc, project, old.type(), old.status(), WorkItemStatus.READY_FOR_TEST);
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            if (!eligibility.canPerform(reviewer, project, ProjectAction.VERIFY_DEFECT))
                throw new IllegalArgumentException("reviewer unavailable");
            long version = Math.addExact(expectedVersion, 1);
            jdbc.update(
                    "UPDATE work_items SET status=?,assignee_issuer=?,assignee_subject=?,version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                    WorkItemStatus.READY_FOR_TEST.name(),
                    reviewer.issuer(),
                    reviewer.subject(),
                    version,
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            jdbc.update(
                    "INSERT INTO work_item_history (tenant_id,project_id,item_id,version,old_status,new_status,actor_issuer,actor_subject,occurred_at,reason) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6),NULL)",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString(),
                    version,
                    old.status().name(),
                    WorkItemStatus.READY_FOR_TEST.name(),
                    context.subject().issuer(),
                    context.subject().subject());
            saveAssignmentHistory(
                    context,
                    project,
                    id,
                    version,
                    old.assigneeIssuer(),
                    old.assigneeSubject(),
                    reviewer.issuer(),
                    reviewer.subject());
            return new WorkItemView(
                    id,
                    project,
                    old.title(),
                    WorkItemStatus.READY_FOR_TEST,
                    version,
                    reviewer.issuer(),
                    reviewer.subject(),
                    old.type());
        });
    }

    private void saveAssignmentHistory(
            TrustedRequestContext context,
            ProjectRef project,
            WorkItemId id,
            long version,
            String oldIssuer,
            String oldSubject,
            String newIssuer,
            String newSubject) {
        jdbc.update(
                "INSERT INTO work_item_assignment_history VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                project.tenantId().value(),
                project.localId(),
                id.value().toString(),
                version,
                oldIssuer,
                oldSubject,
                newIssuer,
                newSubject,
                context.subject().issuer(),
                context.subject().subject());
    }

    private SubjectRef originalDeveloper(ProjectRef project, WorkItemId id) {
        record Identity(String issuer, String subject) {}
        var rows = jdbc.query(
                "SELECT a.old_issuer,a.old_subject FROM work_item_history h JOIN work_item_assignment_history a ON a.tenant_id=h.tenant_id AND a.project_id=h.project_id AND a.item_id=h.item_id AND a.version=h.version WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND h.item_id=? AND h.new_status=? ORDER BY h.version DESC LIMIT 1",
                (rs, n) -> new Identity(rs.getString(1), rs.getString(2)),
                project.tenantId().value(),
                project.localId(),
                id.value().toString(),
                WorkItemStatus.READY_FOR_TEST.name());
        if (rows.isEmpty()
                || rows.getFirst().issuer() == null
                || rows.getFirst().subject() == null) return null;
        var value = new SubjectRef(rows.getFirst().issuer(), rows.getFirst().subject(), true);
        return eligibility.canPerform(value, project, ProjectAction.UPDATE_WORK_ITEM) ? value : null;
    }

    private void requireStatusAccess(TrustedRequestContext context,ProjectRef project,boolean allowVerifier) {
        try { access.requireAccess(context,project,ProjectAction.UPDATE_WORK_ITEM); }
        catch (ProjectAccessDeniedException denied) {
            if (!allowVerifier) throw denied;
            access.requireAccess(context,project,ProjectAction.VIEW);
            access.requireAccess(context,project,ProjectAction.VERIFY_DEFECT);
        }
    }

    private SubjectRef reopenedDefectHandler(ProjectRef project, WorkItemId id, WorkItemView current) {
        var tenant=project.tenantId().value();var projectId=project.localId();var itemId=id.value().toString();
        Long completed=jdbc.queryForObject("SELECT MAX(version) FROM work_item_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? AND BINARY new_status=BINARY 'DONE'",Long.class,tenant,projectId,itemId);
        Long assigned=jdbc.queryForObject("SELECT MAX(version) FROM work_item_assignment_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",Long.class,tenant,projectId,itemId);
        // A later explicit assignment, including clearing the assignee, takes precedence over the historical developer.
        if(completed==null || assigned!=null && assigned>completed){
            if(current.assigneeIssuer()==null || current.assigneeSubject()==null)return null;
            var chosen=new SubjectRef(current.assigneeIssuer(),current.assigneeSubject(),true);
            return eligibility.canView(chosen,project)?chosen:null;
        }
        return originalDeveloper(project,id);
    }

    @Override
    public WorkItemView verifyDefect(
            TrustedRequestContext context,
            ProjectRef project,
            WorkItemId id,
            long expectedVersion,
            DefectVerificationResult result,
            String notes) {
        Objects.requireNonNull(project);
        Objects.requireNonNull(id);
        Objects.requireNonNull(result);
        if (expectedVersion < 1
                || notes == null
                || notes.isBlank()
                || notes.strip().length() > 1000) throw new IllegalArgumentException("verification notes required");
        access.requireAccess(context, project, ProjectAction.VIEW);
        access.requireAccess(context, project, ProjectAction.VERIFY_DEFECT);
        return transactions.execute(tx -> {
            var rows = jdbc.query(
                    "SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs, n) -> new WorkItemView(
                            id,
                            project,
                            rs.getString(1),
                            WorkItemStatus.valueOf(rs.getString(2)),
                            rs.getLong(3),
                            rs.getString(4),
                            rs.getString(5),
                            WorkItemType.valueOf(rs.getString(6))),
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var item = rows.getFirst();
            if (item.version() != expectedVersion) throw new WorkItemConflictException();
            if (item.type() != WorkItemType.DEFECT || item.status() != WorkItemStatus.READY_FOR_TEST)
                throw new IllegalArgumentException("defect not ready for verification");
            access.requireAccess(context, project, ProjectAction.VIEW);
            access.requireAccess(context, project, ProjectAction.VERIFY_DEFECT);
            var next = result == DefectVerificationResult.PASS ? WorkItemStatus.DONE : WorkItemStatus.IN_PROGRESS;
            WorkItemWorkflowConfiguration.requireTransition(jdbc, project, item.type(), item.status(), next);
            var developer = result == DefectVerificationResult.FAIL ? originalDeveloper(project, id) : null;
            String issuer = result == DefectVerificationResult.FAIL ? (developer == null ? null : developer.issuer()) : item.assigneeIssuer();
            String subject = result == DefectVerificationResult.FAIL ? (developer == null ? null : developer.subject()) : item.assigneeSubject();
            long version = Math.addExact(expectedVersion, 1);
            String text = notes.strip();
            jdbc.update(
                    "UPDATE work_items SET status=?,assignee_issuer=?,assignee_subject=?,version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                    next.name(),
                    issuer,
                    subject,
                    version,
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            if (!Objects.equals(issuer, item.assigneeIssuer()) || !Objects.equals(subject, item.assigneeSubject()))
                saveAssignmentHistory(
                        context, project, id, version, item.assigneeIssuer(), item.assigneeSubject(), issuer, subject);
            jdbc.update(
                    "INSERT INTO defect_verifications VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString(),
                    version,
                    result.name(),
                    text,
                    context.subject().issuer(),
                    context.subject().subject());
            jdbc.update(
                    "INSERT INTO work_item_history (tenant_id,project_id,item_id,version,old_status,new_status,actor_issuer,actor_subject,occurred_at,reason) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6),?)",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString(),
                    version,
                    item.status().name(),
                    next.name(),
                    context.subject().issuer(),
                    context.subject().subject(),
                    (result == DefectVerificationResult.PASS ? "复测通过" : "复测未通过"));
            return new WorkItemView(id, project, item.title(), next, version, issuer, subject, item.type());
        });
    }

    @Override
    public List<DefectVerification> defectVerifications(
            TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        var item = get(context, project, id);
        if (item.type() != WorkItemType.DEFECT) throw new IllegalArgumentException("not a defect");
        var result = jdbc.query(
                "SELECT version,result,notes,actor_issuer,actor_subject,occurred_at FROM defect_verifications WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs, n) -> new DefectVerification(
                        rs.getLong(1),
                        DefectVerificationResult.valueOf(rs.getString(2)),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getTimestamp(6, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")))
                                .toInstant()),
                project.tenantId().value(),
                project.localId(),
                id.value().toString());
        access.requireAccess(context, project, ProjectAction.VIEW);
        return result;
    }

    @Override
    public WorkItemView assign(
            TrustedRequestContext context,
            ProjectRef project,
            WorkItemId id,
            long expectedVersion,
            SubjectRef assignee) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(project);
        if (expectedVersion < 1) throw new IllegalArgumentException("invalid version");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        if (assignee != null
                && (!assignee.active()
                        || assignee.issuer().length() > 255
                        || assignee.subject().length() > 255
                        || !eligibility.canView(assignee, project)))
            throw new IllegalArgumentException("assignee unavailable");
        return transactions.execute(tx -> {
            var rows = jdbc.query(
                    "SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs, n) -> new WorkItemView(
                            id,
                            project,
                            rs.getString(1),
                            WorkItemStatus.valueOf(rs.getString(2)),
                            rs.getLong(3),
                            rs.getString(4),
                            rs.getString(5),
                            WorkItemType.valueOf(rs.getString(6))),
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var old = rows.getFirst();
            if (old.version() != expectedVersion) throw new WorkItemConflictException();
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            if (assignee != null && !eligibility.canView(assignee, project))
                throw new IllegalArgumentException("assignee unavailable");
            String issuer = assignee == null ? null : assignee.issuer();
            String subject = assignee == null ? null : assignee.subject();
            if (Objects.equals(old.assigneeIssuer(), issuer) && Objects.equals(old.assigneeSubject(), subject))
                return old;
            long version = Math.addExact(expectedVersion, 1);
            jdbc.update(
                    "UPDATE work_items SET assignee_issuer=?,assignee_subject=?,version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? AND version=?",
                    issuer,
                    subject,
                    version,
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString(),
                    expectedVersion);
            jdbc.update(
                    "INSERT INTO work_item_assignment_history VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString(),
                    version,
                    old.assigneeIssuer(),
                    old.assigneeSubject(),
                    issuer,
                    subject,
                    context.subject().issuer(),
                    context.subject().subject());
            return new WorkItemView(id, project, old.title(), old.status(), version, issuer, subject, old.type());
        });
    }

    @Override
    public List<WorkItemAssignmentEntry> assignmentHistory(
            TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query(
                "SELECT version,old_issuer,old_subject,new_issuer,new_subject,actor_issuer,actor_subject,occurred_at FROM work_item_assignment_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs, n) -> new WorkItemAssignmentEntry(
                        rs.getLong(1),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getString(6),
                        rs.getString(7),
                        rs.getTimestamp(8, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")))
                                .toInstant()),
                project.tenantId().value(),
                project.localId(),
                id.value().toString());
    }

    @Override
    public WorkItemView linkRequirement(
            TrustedRequestContext context,
            ProjectRef project,
            WorkItemId id,
            long expectedVersion,
            UUID requirementId,
            long requirementVersion) {
        Objects.requireNonNull(requirementId);
        if (requirementVersion < 1) throw new IllegalArgumentException("invalid requirement version");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        requirements.verify(context, project, requirementId, requirementVersion);
        return changeRequirementLink(
                context, project, id, expectedVersion, new WorkItemRequirementLink(requirementId, requirementVersion));
    }

    @Override
    public WorkItemView unlinkRequirement(
            TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        return changeRequirementLink(context, project, id, expectedVersion, null);
    }

    private WorkItemView changeRequirementLink(
            TrustedRequestContext context,
            ProjectRef project,
            WorkItemId id,
            long expectedVersion,
            WorkItemRequirementLink next) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(project);
        if (expectedVersion < 1) throw new IllegalArgumentException("invalid version");
        return transactions.execute(tx -> {
            var rows = jdbc.query(
                    "SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs, n) -> new WorkItemView(
                            id,
                            project,
                            rs.getString(1),
                            WorkItemStatus.valueOf(rs.getString(2)),
                            rs.getLong(3),
                            rs.getString(4),
                            rs.getString(5),
                            WorkItemType.valueOf(rs.getString(6))),
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var item = rows.getFirst();
            if (item.version() != expectedVersion) throw new WorkItemConflictException();
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            if (next != null) requirements.verify(context, project, next.requirementId(), next.requirementVersion());
            var old = findRequirementLink(project, id);
            if (Objects.equals(old, next)) return item;
            long version = Math.addExact(expectedVersion, 1);
            jdbc.update(
                    "UPDATE work_items SET version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                    version,
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            jdbc.update(
                    "DELETE FROM work_item_requirement_links WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            if (next != null)
                jdbc.update(
                        "INSERT INTO work_item_requirement_links VALUES (?,?,?,?,?)",
                        project.tenantId().value(),
                        project.localId(),
                        id.value().toString(),
                        next.requirementId().toString(),
                        next.requirementVersion());
            jdbc.update(
                    "INSERT INTO work_item_requirement_link_history VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString(),
                    version,
                    old == null ? null : old.requirementId().toString(),
                    old == null ? null : old.requirementVersion(),
                    next == null ? null : next.requirementId().toString(),
                    next == null ? null : next.requirementVersion(),
                    context.subject().issuer(),
                    context.subject().subject());
            return new WorkItemView(
                    id,
                    project,
                    item.title(),
                    item.status(),
                    version,
                    item.assigneeIssuer(),
                    item.assigneeSubject(),
                    item.type());
        });
    }

    @Override
    public WorkItemRequirementLink requirementLink(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var result = findRequirementLink(project, id);
        access.requireAccess(context, project, ProjectAction.VIEW);
        return result;
    }

    @Override
    public RequirementWorkItemPage linkedWorkItems(
            TrustedRequestContext context, ProjectRef project, UUID requirementId, UUID after, int limit) {
        return linkedWorkItems(context,project,requirementId,after,limit,null);
    }
    @Override
    public RequirementWorkItemPage linkedWorkItems(
            TrustedRequestContext context, ProjectRef project, UUID requirementId, UUID after, int limit, WorkItemStatus status) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        Objects.requireNonNull(requirementId);
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        var cursor = after == null ? null : after.toString();
        var rows = jdbc.query(
                "SELECT w.id,w.title,w.status,w.version,w.assignee_issuer,w.assignee_subject,w.item_type,l.requirement_version,p.due_date,p.priority,CASE WHEN BINARY w.status=BINARY 'BLOCKED' THEN (SELECT h.reason FROM work_item_history h WHERE h.tenant_id=w.tenant_id AND h.project_id=w.project_id AND h.item_id=w.id AND BINARY h.new_status=BINARY 'BLOCKED' ORDER BY h.version DESC LIMIT 1) ELSE NULL END FROM work_item_requirement_links l JOIN work_items w ON w.tenant_id=l.tenant_id AND w.project_id=l.project_id AND w.id=l.item_id LEFT JOIN work_item_plans p ON p.tenant_id=w.tenant_id AND p.project_id=w.project_id AND p.item_id=w.id WHERE BINARY l.tenant_id=BINARY ? AND BINARY l.project_id=BINARY ? AND l.requirement_id=? AND (? IS NULL OR BINARY w.status=BINARY ?) AND (? IS NULL OR l.item_id > ?) ORDER BY l.item_id LIMIT ?",
                (rs, n) -> new RequirementWorkItemPage.Entry(
                        new WorkItemView(
                                new WorkItemId(UUID.fromString(rs.getString(1))),
                                project,
                                rs.getString(2),
                                WorkItemStatus.valueOf(rs.getString(3)),
                                rs.getLong(4),
                                rs.getString(5),
                                rs.getString(6),
                                WorkItemType.valueOf(rs.getString(7))),
                        rs.getLong(8),rs.getObject(9,java.time.LocalDate.class),rs.getString(10),rs.getString(11)),
                project.tenantId().value(),
                project.localId(),
                requirementId.toString(),
                status==null?null:status.name(),
                status==null?null:status.name(),
                cursor,
                cursor,
                limit + 1);
        var selected = rows.subList(0, Math.min(limit, rows.size()));
        access.requireAccess(context, project, ProjectAction.VIEW);
        return new RequirementWorkItemPage(
                selected, rows.size() > limit ? selected.getLast().item().id().value() : null);
    }

    @Override public WorkItemRequirementLinkService.Summary linkedWorkSummary(TrustedRequestContext context,ProjectRef project,UUID requirementId,long requirementVersion) {
        access.requireAccess(context,project,ProjectAction.VIEW);
        if(requirementId==null||requirementVersion<1)throw new IllegalArgumentException("invalid requirement version");
        var result=jdbc.queryForObject("SELECT COUNT(*),COALESCE(SUM(BINARY w.status=BINARY 'TODO'),0),COALESCE(SUM(BINARY w.status=BINARY 'IN_PROGRESS'),0),COALESCE(SUM(BINARY w.status=BINARY 'BLOCKED'),0),COALESCE(SUM(BINARY w.status=BINARY 'READY_FOR_TEST'),0),COALESCE(SUM(BINARY w.status=BINARY 'DONE'),0),COALESCE(SUM(CASE WHEN BINARY w.status IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST','DONE') THEN 0 ELSE 1 END),0),COALESCE(SUM(l.requirement_version>0 AND l.requirement_version<?),0),COALESCE(SUM(l.requirement_version=?),0),COALESCE(SUM(l.requirement_version>?),0),COALESCE(SUM(l.requirement_version IS NULL OR l.requirement_version<=0),0) FROM work_item_requirement_links l JOIN work_items w ON BINARY w.tenant_id=BINARY l.tenant_id AND BINARY w.project_id=BINARY l.project_id AND w.id=l.item_id WHERE BINARY l.tenant_id=BINARY ? AND BINARY l.project_id=BINARY ? AND BINARY l.requirement_id=BINARY ?",(rs,n)->new WorkItemRequirementLinkService.Summary(rs.getLong(1),rs.getLong(2),rs.getLong(3),rs.getLong(4),rs.getLong(5),rs.getLong(6),rs.getLong(7),rs.getLong(8),rs.getLong(9),rs.getLong(10),rs.getLong(11)),requirementVersion,requirementVersion,requirementVersion,project.tenantId().value(),project.localId(),requirementId.toString());
        access.requireAccess(context,project,ProjectAction.VIEW);return Objects.requireNonNull(result);
    }

    private WorkItemRequirementLink findRequirementLink(ProjectRef project, WorkItemId id) {
        return jdbc
                .query(
                        "SELECT requirement_id,requirement_version FROM work_item_requirement_links WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",
                        (rs, n) -> new WorkItemRequirementLink(UUID.fromString(rs.getString(1)), rs.getLong(2)),
                        project.tenantId().value(),
                        project.localId(),
                        id.value().toString())
                .stream()
                .findFirst()
                .orElse(null);
    }

    @Override
    public List<WorkItemRequirementLinkEvent> requirementLinkHistory(
            TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var result = jdbc.query(
                "SELECT version,old_requirement_id,old_requirement_version,new_requirement_id,new_requirement_version,actor_issuer,actor_subject,occurred_at FROM work_item_requirement_link_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs, n) -> new WorkItemRequirementLinkEvent(
                        rs.getLong(1),
                        nullableUuid(rs.getString(2)),
                        rs.getObject(3, Long.class),
                        nullableUuid(rs.getString(4)),
                        rs.getObject(5, Long.class),
                        rs.getString(6),
                        rs.getString(7),
                        rs.getTimestamp(8, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")))
                                .toInstant()),
                project.tenantId().value(),
                project.localId(),
                id.value().toString());
        access.requireAccess(context, project, ProjectAction.VIEW);
        return result;
    }

    private static UUID nullableUuid(String value) {
        return value == null ? null : UUID.fromString(value);
    }

    private void requireDefect(ProjectRef project, WorkItemId id, boolean lock) {
        var types=jdbc.query("SELECT item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?"+(lock?" FOR UPDATE":""),(rs,n)->rs.getString(1),project.tenantId().value(),project.localId(),id.value().toString());
        if (types.size()!=1 || !"DEFECT".equals(types.getFirst())) throw new IllegalArgumentException("defect not found");
    }
    private SeverityState readSeverity(ProjectRef project, WorkItemId id) {
        var rows=jdbc.query("SELECT severity,revision FROM work_item_severity WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",(rs,n)->new SeverityState(rs.getString(1)==null?null:Severity.valueOf(rs.getString(1)),rs.getLong(2)),project.tenantId().value(),project.localId(),id.value().toString());
        return rows.isEmpty()?new SeverityState(null,0):rows.getFirst();
    }
    @Override public SeverityState severity(TrustedRequestContext actor, ProjectRef project, WorkItemId id) {
        access.requireAccess(actor,project,ProjectAction.VIEW);requireDefect(project,id,false);var value=readSeverity(project,id);access.requireAccess(actor,project,ProjectAction.VIEW);return value;
    }
    @Override public SeverityState setSeverity(TrustedRequestContext actor, ProjectRef project, WorkItemId id, long expected, UUID requestId, Severity value) {
        Objects.requireNonNull(id);Objects.requireNonNull(requestId);if(expected<0 || expected==Long.MAX_VALUE)throw new IllegalArgumentException("invalid revision");access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);
        try{return transactions.execute(status->{requireDefect(project,id,true);access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);
            var prior=jdbc.query("SELECT tenant_id,project_id,item_id,revision,current_severity,actor_issuer,actor_subject FROM work_item_severity_history WHERE request_id=?",(rs,n)->new Object[]{rs.getString(1),rs.getString(2),rs.getString(3),rs.getLong(4),rs.getString(5),rs.getString(6),rs.getString(7)},requestId.toString());
            if(!prior.isEmpty()){var row=prior.getFirst();if(!project.tenantId().value().equals(row[0])||!project.localId().equals(row[1])||!id.value().toString().equals(row[2])||!Objects.equals(expected+1,row[3])||!Objects.equals(value==null?null:value.name(),row[4])||!actor.subject().issuer().equals(row[5])||!actor.subject().subject().equals(row[6]))throw new WorkItemConflictException();return new SeverityState(value,expected+1);}
            var current=readSeverity(project,id);if(current.revision()!=expected)throw new WorkItemConflictException();long next=expected+1;
            jdbc.update("INSERT INTO work_item_severity (tenant_id,project_id,item_id,severity,revision) VALUES (?,?,?,?,?) ON DUPLICATE KEY UPDATE severity=VALUES(severity),revision=VALUES(revision)",project.tenantId().value(),project.localId(),id.value().toString(),value==null?null:value.name(),next);
            jdbc.update("INSERT INTO work_item_severity_history VALUES (?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",project.tenantId().value(),project.localId(),id.value().toString(),next,current.severity()==null?null:current.severity().name(),value==null?null:value.name(),requestId.toString(),actor.subject().issuer(),actor.subject().subject());return new SeverityState(value,next);
        });}catch(DuplicateKeyException duplicate){throw new WorkItemConflictException();}
    }
    @Override public List<SeverityChange> severityHistory(TrustedRequestContext actor, ProjectRef project, WorkItemId id) {
        access.requireAccess(actor,project,ProjectAction.VIEW);requireDefect(project,id,false);var rows=jdbc.query("SELECT revision,previous_severity,current_severity,actor_issuer,actor_subject,occurred_at FROM work_item_severity_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY revision DESC LIMIT 100",(rs,n)->new SeverityChange(rs.getLong(1),rs.getString(2)==null?null:Severity.valueOf(rs.getString(2)),rs.getString(3)==null?null:Severity.valueOf(rs.getString(3)),rs.getString(4),rs.getString(5),rs.getTimestamp(6,Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant()),project.tenantId().value(),project.localId(),id.value().toString());access.requireAccess(actor,project,ProjectAction.VIEW);return List.copyOf(rows);
    }

    @Override
    public WorkItemDetailsView details(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows = jdbc.query(
                "SELECT w.version,d.description,d.reproduction,d.expected_result,d.actual_result FROM work_items w LEFT JOIN work_item_details d ON d.tenant_id=w.tenant_id AND d.project_id=w.project_id AND d.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND w.id=?",
                (rs, n) -> new WorkItemDetailsView(
                        rs.getLong(1),
                        new WorkItemDetails(rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5))),
                project.tenantId().value(),
                project.localId(),
                id.value().toString());
        return rows.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("work item not found"));
    }

    @Override
    public WorkItemView updateDetails(
            TrustedRequestContext context,
            ProjectRef project,
            WorkItemId id,
            long expectedVersion,
            WorkItemDetails next) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(project);
        Objects.requireNonNull(next);
        if (expectedVersion < 1) throw new IllegalArgumentException("invalid version");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        return transactions.execute(tx -> {
            var rows = jdbc.query(
                    "SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs, n) -> new WorkItemView(
                            id,
                            project,
                            rs.getString(1),
                            WorkItemStatus.valueOf(rs.getString(2)),
                            rs.getLong(3),
                            rs.getString(4),
                            rs.getString(5),
                            WorkItemType.valueOf(rs.getString(6))),
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var item = rows.getFirst();
            if (item.version() != expectedVersion) throw new WorkItemConflictException();
            if (item.type() != WorkItemType.DEFECT
                    && (!next.reproduction().isBlank()
                            || !next.expected().isBlank()
                            || !next.actual().isBlank()))
                throw new IllegalArgumentException("defect fields require defect type");
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            var old = findDetails(project, id);
            if (old.equals(next)) return item;
            long version = Math.addExact(expectedVersion, 1);
            jdbc.update(
                    "UPDATE work_items SET version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                    version,
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            jdbc.update(
                    "DELETE FROM work_item_details WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            jdbc.update(
                    "INSERT INTO work_item_details VALUES (?,?,?,?,?,?,?)",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString(),
                    next.description(),
                    next.reproduction(),
                    next.expected(),
                    next.actual());
            jdbc.update(
                    "INSERT INTO work_item_detail_history VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString(),
                    version,
                    old.description(),
                    old.reproduction(),
                    old.expected(),
                    old.actual(),
                    next.description(),
                    next.reproduction(),
                    next.expected(),
                    next.actual(),
                    context.subject().issuer(),
                    context.subject().subject());
            return new WorkItemView(
                    id,
                    project,
                    item.title(),
                    item.status(),
                    version,
                    item.assigneeIssuer(),
                    item.assigneeSubject(),
                    item.type());
        });
    }

    private WorkItemDetails findDetails(ProjectRef project, WorkItemId id) {
        return jdbc
                .query(
                        "SELECT description,reproduction,expected_result,actual_result FROM work_item_details WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",
                        (rs, n) ->
                                new WorkItemDetails(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)),
                        project.tenantId().value(),
                        project.localId(),
                        id.value().toString())
                .stream()
                .findFirst()
                .orElse(WorkItemDetails.empty());
    }

    @Override
    public List<WorkItemDetailHistoryEntry> detailHistory(
            TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query(
                "SELECT version,old_description,old_reproduction,old_expected,old_actual,new_description,new_reproduction,new_expected,new_actual,actor_issuer,actor_subject,occurred_at FROM work_item_detail_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs, n) -> new WorkItemDetailHistoryEntry(
                        rs.getLong(1),
                        new WorkItemDetails(rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)),
                        new WorkItemDetails(rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9)),
                        rs.getString(10),
                        rs.getString(11),
                        rs.getTimestamp(12, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")))
                                .toInstant()),
                project.tenantId().value(),
                project.localId(),
                id.value().toString());
    }

    @Override
    public WorkItemEstimateView estimate(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows = jdbc.query(
                "SELECT w.version,e.hours FROM work_items w LEFT JOIN work_item_estimates e ON e.tenant_id=w.tenant_id AND e.project_id=w.project_id AND e.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND w.id=?",
                (rs, n) -> new WorkItemEstimateView(rs.getLong(1), rs.getBigDecimal(2)),
                project.tenantId().value(),
                project.localId(),
                id.value().toString());
        return rows.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("work item not found"));
    }

    @Override
    public WorkItemView updateEstimate(
            TrustedRequestContext context,
            ProjectRef project,
            WorkItemId id,
            long expectedVersion,
            java.math.BigDecimal hours) {
        Objects.requireNonNull(project);
        Objects.requireNonNull(id);
        if (expectedVersion < 1
                || (hours != null
                        && (hours.signum() <= 0
                                || hours.compareTo(new java.math.BigDecimal("999999.99")) > 0
                                || hours.stripTrailingZeros().scale() > 2)))
            throw new IllegalArgumentException("invalid estimate");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        return transactions.execute(tx -> {
            var rows = jdbc.query(
                    "SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs, n) -> new WorkItemView(
                            id,
                            project,
                            rs.getString(1),
                            WorkItemStatus.valueOf(rs.getString(2)),
                            rs.getLong(3),
                            rs.getString(4),
                            rs.getString(5),
                            WorkItemType.valueOf(rs.getString(6))),
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var item = rows.getFirst();
            if (item.version() != expectedVersion) throw new WorkItemConflictException();
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            var existing = jdbc.query(
                    "SELECT hours FROM work_item_estimates WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",
                    (rs, n) -> rs.getBigDecimal(1),
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            var previous = existing.isEmpty() ? null : existing.getFirst();
            if ((previous == null && hours == null)
                    || (previous != null && hours != null && previous.compareTo(hours) == 0)) return item;
            long version = Math.addExact(expectedVersion, 1);
            jdbc.update(
                    "UPDATE work_items SET version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                    version,
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            jdbc.update(
                    "DELETE FROM work_item_estimates WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            if (hours != null)
                jdbc.update(
                        "INSERT INTO work_item_estimates VALUES (?,?,?,?)",
                        project.tenantId().value(),
                        project.localId(),
                        id.value().toString(),
                        hours);
            jdbc.update(
                    "INSERT INTO work_item_estimate_history VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString(),
                    version,
                    previous,
                    hours,
                    context.subject().issuer(),
                    context.subject().subject());
            return new WorkItemView(
                    id,
                    project,
                    item.title(),
                    item.status(),
                    version,
                    item.assigneeIssuer(),
                    item.assigneeSubject(),
                    item.type());
        });
    }

    @Override
    public List<WorkItemEstimateHistoryEntry> estimateHistory(
            TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        estimate(context, project, id);
        return jdbc.query(
                "SELECT version,previous_hours,current_hours,actor_issuer,actor_subject,occurred_at FROM work_item_estimate_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs, n) -> new WorkItemEstimateHistoryEntry(
                        rs.getLong(1),
                        rs.getBigDecimal(2),
                        rs.getBigDecimal(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getTimestamp(6, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")))
                                .toInstant()),
                project.tenantId().value(),
                project.localId(),
                id.value().toString());
    }

    @Override
    public WorkItemPlanView plan(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var rows = jdbc.query(
                "SELECT w.version,w.title,p.priority,p.start_date,p.due_date FROM work_items w LEFT JOIN work_item_plans p ON p.tenant_id=w.tenant_id AND p.project_id=w.project_id AND p.item_id=w.id WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND w.id=?",
                (rs, n) -> new WorkItemPlanView(
                        rs.getLong(1),
                        new WorkItemPlan(
                                rs.getString(2),
                                rs.getString(3) == null
                                        ? WorkItemPriority.NORMAL
                                        : WorkItemPriority.valueOf(rs.getString(3)),
                                rs.getObject(4, java.time.LocalDate.class),
                                rs.getObject(5, java.time.LocalDate.class))),
                project.tenantId().value(),
                project.localId(),
                id.value().toString());
        return rows.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("work item not found"));
    }

    @Override
    public WorkItemView updatePlan(
            TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemPlan next) {
        Objects.requireNonNull(project);
        Objects.requireNonNull(id);
        Objects.requireNonNull(next);
        if (expectedVersion < 1) throw new IllegalArgumentException("invalid version");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        return transactions.execute(tx -> {
            var rows = jdbc.query(
                    "SELECT title,status,version,assignee_issuer,assignee_subject,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? FOR UPDATE",
                    (rs, n) -> new WorkItemView(
                            id,
                            project,
                            rs.getString(1),
                            WorkItemStatus.valueOf(rs.getString(2)),
                            rs.getLong(3),
                            rs.getString(4),
                            rs.getString(5),
                            WorkItemType.valueOf(rs.getString(6))),
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var item = rows.getFirst();
            if (item.version() != expectedVersion) throw new WorkItemConflictException();
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            var old = findPlan(project, id, item.title());
            if (old.equals(next)) return item;
            long version = Math.addExact(expectedVersion, 1);
            jdbc.update(
                    "UPDATE work_items SET title=?,version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                    next.title(),
                    version,
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            jdbc.update(
                    "DELETE FROM work_item_plans WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString());
            jdbc.update(
                    "INSERT INTO work_item_plans VALUES (?,?,?,?,?,?)",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString(),
                    next.priority().name(),
                    next.startDate(),
                    next.dueDate());
            jdbc.update(
                    "INSERT INTO work_item_plan_history VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                    project.tenantId().value(),
                    project.localId(),
                    id.value().toString(),
                    version,
                    old.title(),
                    old.priority().name(),
                    old.startDate(),
                    old.dueDate(),
                    next.title(),
                    next.priority().name(),
                    next.startDate(),
                    next.dueDate(),
                    context.subject().issuer(),
                    context.subject().subject());
            return new WorkItemView(
                    id,
                    project,
                    next.title(),
                    item.status(),
                    version,
                    item.assigneeIssuer(),
                    item.assigneeSubject(),
                    item.type());
        });
    }

    private WorkItemPlan findPlan(ProjectRef project, WorkItemId id, String title) {
        return jdbc
                .query(
                        "SELECT priority,start_date,due_date FROM work_item_plans WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",
                        (rs, n) -> new WorkItemPlan(
                                title,
                                WorkItemPriority.valueOf(rs.getString(1)),
                                rs.getObject(2, java.time.LocalDate.class),
                                rs.getObject(3, java.time.LocalDate.class)),
                        project.tenantId().value(),
                        project.localId(),
                        id.value().toString())
                .stream()
                .findFirst()
                .orElse(new WorkItemPlan(title, WorkItemPriority.NORMAL, null, null));
    }

    @Override
    public List<WorkItemPlanHistoryEntry> planHistory(
            TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query(
                "SELECT version,old_title,old_priority,old_start,old_due,new_title,new_priority,new_start,new_due,actor_issuer,actor_subject,occurred_at FROM work_item_plan_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs, n) -> new WorkItemPlanHistoryEntry(
                        rs.getLong(1),
                        new WorkItemPlan(
                                rs.getString(2),
                                WorkItemPriority.valueOf(rs.getString(3)),
                                rs.getObject(4, java.time.LocalDate.class),
                                rs.getObject(5, java.time.LocalDate.class)),
                        new WorkItemPlan(
                                rs.getString(6),
                                WorkItemPriority.valueOf(rs.getString(7)),
                                rs.getObject(8, java.time.LocalDate.class),
                                rs.getObject(9, java.time.LocalDate.class)),
                        rs.getString(10),
                        rs.getString(11),
                        rs.getTimestamp(12, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")))
                                .toInstant()),
                project.tenantId().value(),
                project.localId(),
                id.value().toString());
    }

    @Override
    public WorkItemComment addComment(
            TrustedRequestContext context, ProjectRef project, WorkItemId item, UUID id, String body) {
        return comments.addComment(context, project, item, id, body);
    }

    @Override
    public List<WorkItemComment> comments(TrustedRequestContext context, ProjectRef project, WorkItemId item) {
        return comments.comments(context, project, item);
    }

    @Override
    public WorkItemCommentPage commentPage(
            TrustedRequestContext context, ProjectRef project, WorkItemId item, UUID before, int limit) {
        return comments.commentPage(context, project, item, before, limit);
    }

    @Override
    public List<WorkItemStatusActivity> recentStatusChanges(
            TrustedRequestContext context, ProjectRef project, int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid limit");
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query(
                "SELECT h.item_id,w.title,w.item_type,h.version,h.old_status,h.new_status,h.actor_subject,h.occurred_at,h.actor_issuer FROM work_item_history h JOIN work_items w ON w.tenant_id=h.tenant_id AND w.project_id=h.project_id AND w.id=h.item_id WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? ORDER BY h.occurred_at DESC,h.item_id DESC,h.version DESC LIMIT ?",
                (rs, n) -> new WorkItemStatusActivity(
                        new WorkItemId(UUID.fromString(rs.getString(1))),
                        rs.getString(2),
                        WorkItemType.valueOf(rs.getString(3)),
                        rs.getLong(4),
                        WorkItemStatus.valueOf(rs.getString(5)),
                        WorkItemStatus.valueOf(rs.getString(6)),
                        rs.getString(7),
                        rs.getTimestamp(8, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")))
                                .toInstant(),
                        rs.getString(9)),
                project.tenantId().value(),
                project.localId(),
                limit);
    }

    @Override
    public List<WorkItemHistoryEntry> history(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query(
                "SELECT version,old_status,new_status,actor_issuer,actor_subject,occurred_at,reason FROM work_item_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs, n) -> new WorkItemHistoryEntry(
                        rs.getLong(1),
                        WorkItemStatus.valueOf(rs.getString(2)),
                        WorkItemStatus.valueOf(rs.getString(3)),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getTimestamp(6, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")))
                                .toInstant(),
                        rs.getString(7)),
                project.tenantId().value(),
                project.localId(),
                id.value().toString());
    }
}
