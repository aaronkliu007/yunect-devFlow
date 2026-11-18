package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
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

public final class JdbcWorkItemService implements IdempotentWorkItemCommandService, WorkItemQueryService, WorkItemStatusService {
    private final JdbcTemplate jdbc;
    private final ProjectAccessPort access;
    private final TransactionTemplate transactions;
    public JdbcWorkItemService(DataSource dataSource, ProjectAccessPort access) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(dataSource));
        this.access = Objects.requireNonNull(access);
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }
    @Override public WorkItemView create(TrustedRequestContext context, CreateWorkItemCommand command) {
        return create(context, new WorkItemId(UUID.randomUUID()), command);
    }
    @Override public WorkItemView create(TrustedRequestContext context, WorkItemId id, CreateWorkItemCommand command) {
        Objects.requireNonNull(id); Objects.requireNonNull(command);
        access.requireAccess(context, command.project(), ProjectAction.CREATE_WORK_ITEM);
        if (command.title().length() > 255 || command.title().getBytes(StandardCharsets.UTF_8).length > 1020)
            throw new IllegalArgumentException("title too long");
        try {
            jdbc.update("INSERT INTO work_items (id,tenant_id,project_id,title,creator_issuer,creator_subject,created_at) VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6))", id.value().toString(), command.project().tenantId().value(),
                    command.project().localId(), command.title(), context.subject().issuer(), context.subject().subject());
        } catch (DuplicateKeyException duplicate) {
            record Existing(boolean same, WorkItemStatus status, long version) {}
            var same = jdbc.query("SELECT tenant_id,project_id,title,creator_issuer,creator_subject,status,version FROM work_items WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?", (rs, n) -> new Existing(
                    command.project().tenantId().value().equals(rs.getString(1)) && command.project().localId().equals(rs.getString(2))
                    && command.title().equals(rs.getString(3)) && context.subject().issuer().equals(rs.getString(4))
                    && context.subject().subject().equals(rs.getString(5)), WorkItemStatus.valueOf(rs.getString(6)), rs.getLong(7)), id.value().toString(), command.project().tenantId().value(), command.project().localId());
            if (same.size() != 1 || !same.getFirst().same()) throw new WorkItemConflictException();
            return new WorkItemView(id, command.project(), command.title(), same.getFirst().status(), same.getFirst().version());
        }
        return new WorkItemView(id, command.project(), command.title());
    }
    @Override public List<WorkItemView> list(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT id,title,status,version FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? ORDER BY created_at DESC,id DESC LIMIT 100",
                (rs, n) -> new WorkItemView(new WorkItemId(UUID.fromString(rs.getString(1))), project, rs.getString(2), WorkItemStatus.valueOf(rs.getString(3)), rs.getLong(4)), project.tenantId().value(), project.localId());
    }
    @Override public WorkItemView transition(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemStatus next) {
        Objects.requireNonNull(next); Objects.requireNonNull(id);
        if (expectedVersion < 1) throw new IllegalArgumentException("invalid version");
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        return transactions.execute(tx -> {
            var rows = jdbc.query("SELECT title,status,version FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                    (rs, n) -> new WorkItemView(id, project, rs.getString(1), WorkItemStatus.valueOf(rs.getString(2)), rs.getLong(3)),
                    project.tenantId().value(), project.localId(), id.value().toString());
            if (rows.isEmpty()) throw new IllegalArgumentException("work item not found");
            var previous = rows.getFirst();
            if (previous.version() != expectedVersion) throw new WorkItemConflictException();
            if (!previous.status().canMoveTo(next)) throw new IllegalArgumentException("invalid transition");
            long version = Math.addExact(expectedVersion, 1);
            int changed = jdbc.update("UPDATE work_items SET status=?,version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=? AND version=?",
                    next.name(), version, project.tenantId().value(), project.localId(), id.value().toString(), expectedVersion);
            if (changed != 1) throw new WorkItemConflictException();
            jdbc.update("INSERT INTO work_item_history VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", project.tenantId().value(), project.localId(),
                    id.value().toString(), version, previous.status().name(), next.name(), context.subject().issuer(), context.subject().subject());
            return new WorkItemView(id, project, previous.title(), next, version);
        });
    }
    @Override public List<WorkItemHistoryEntry> history(TrustedRequestContext context, ProjectRef project, WorkItemId id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT version,old_status,new_status,actor_issuer,actor_subject,occurred_at FROM work_item_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version",
                (rs, n) -> new WorkItemHistoryEntry(rs.getLong(1), WorkItemStatus.valueOf(rs.getString(2)), WorkItemStatus.valueOf(rs.getString(3)),
                        rs.getString(4), rs.getString(5), rs.getTimestamp(6, java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))).toInstant()),
                project.tenantId().value(), project.localId(), id.value().toString());
    }
}
