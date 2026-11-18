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

public final class JdbcWorkItemService implements IdempotentWorkItemCommandService, WorkItemQueryService {
    private final JdbcTemplate jdbc;
    private final ProjectAccessPort access;
    public JdbcWorkItemService(DataSource dataSource, ProjectAccessPort access) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(dataSource));
        this.access = Objects.requireNonNull(access);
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
            jdbc.update("INSERT INTO work_items VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6))", id.value().toString(), command.project().tenantId().value(),
                    command.project().localId(), command.title(), context.subject().issuer(), context.subject().subject());
        } catch (DuplicateKeyException duplicate) {
            var same = jdbc.query("SELECT tenant_id,project_id,title,creator_issuer,creator_subject FROM work_items WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?", (rs, n) ->
                    command.project().tenantId().value().equals(rs.getString(1)) && command.project().localId().equals(rs.getString(2))
                    && command.title().equals(rs.getString(3)) && context.subject().issuer().equals(rs.getString(4))
                    && context.subject().subject().equals(rs.getString(5)), id.value().toString(), command.project().tenantId().value(), command.project().localId());
            if (same.size() != 1 || !same.getFirst()) throw new WorkItemConflictException();
        }
        return new WorkItemView(id, command.project(), command.title());
    }
    @Override public List<WorkItemView> list(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT id,title FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? ORDER BY created_at DESC,id DESC LIMIT 100",
                (rs, n) -> new WorkItemView(new WorkItemId(UUID.fromString(rs.getString(1))), project, rs.getString(2)), project.tenantId().value(), project.localId());
    }
}
