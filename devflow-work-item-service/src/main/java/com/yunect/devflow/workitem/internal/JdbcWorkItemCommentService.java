package com.yunect.devflow.workitem.internal;

import static com.yunect.devflow.workitem.internal.JdbcTimestamps.utcInstant;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectAction;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.WorkItemComment;
import com.yunect.devflow.workitem.api.WorkItemCommentPage;
import com.yunect.devflow.workitem.api.WorkItemCommentService;
import com.yunect.devflow.workitem.api.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Work-item comments (table {@code work_item_comments}).
 *
 * <p>Extracted from {@link JdbcWorkItemService}, which still implements {@link WorkItemCommentService}
 * by delegating here so existing wiring keeps working. New code may depend on this class directly.
 */
public final class JdbcWorkItemCommentService implements WorkItemCommentService {
    private static final int MAX_BODY_BYTES = 65_535;
    private static final int MAX_PAGE_SIZE = 100;
    private static final String SELECT_COMMENT =
            "SELECT id,body,actor_issuer,actor_subject,created_at FROM work_item_comments"
                    + " WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?";

    private final JdbcTemplate jdbc;
    private final ProjectAccessPort access;
    private final TransactionTemplate transactions;

    public JdbcWorkItemCommentService(DataSource dataSource, ProjectAccessPort access) {
        this(
                new JdbcTemplate(Objects.requireNonNull(dataSource)),
                access,
                new TransactionTemplate(new DataSourceTransactionManager(dataSource)));
    }

    /** Shares the JDBC template and transaction manager of an enclosing service. */
    JdbcWorkItemCommentService(JdbcTemplate jdbc, ProjectAccessPort access, TransactionTemplate transactions) {
        this.jdbc = Objects.requireNonNull(jdbc);
        this.access = Objects.requireNonNull(access);
        this.transactions = Objects.requireNonNull(transactions);
    }

    @Override
    public WorkItemComment addComment(
            TrustedRequestContext context, ProjectRef project, WorkItemId item, UUID id, String body) {
        Objects.requireNonNull(project);
        Objects.requireNonNull(item);
        Objects.requireNonNull(id);
        if (body == null || body.isBlank() || body.getBytes(StandardCharsets.UTF_8).length > MAX_BODY_BYTES) {
            throw new IllegalArgumentException("invalid comment");
        }
        access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
        String tenant = project.tenantId().value();
        String projectId = project.localId();
        String itemId = item.value().toString();
        return transactions.execute(tx -> {
            var exists = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",
                    Integer.class,
                    tenant,
                    projectId,
                    itemId);
            if (exists == null || exists != 1) {
                throw new IllegalArgumentException("work item not found");
            }
            // Re-check inside the transaction: access may have been revoked since the first check.
            access.requireAccess(context, project, ProjectAction.UPDATE_WORK_ITEM);
            try {
                jdbc.update(
                        "INSERT INTO work_item_comments VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                        tenant,
                        projectId,
                        itemId,
                        id.toString(),
                        body,
                        context.subject().issuer(),
                        context.subject().subject());
            } catch (DuplicateKeyException ignored) {
                // Idempotent retry with the same client id: verified against the stored row below.
            }
            var row = jdbc.queryForObject(
                    "SELECT body,actor_issuer,actor_subject,created_at FROM work_item_comments"
                            + " WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? AND id=? FOR UPDATE",
                    (rs, n) -> new WorkItemComment(
                            id, rs.getString(1), rs.getString(2), rs.getString(3), utcInstant(rs, 4)),
                    tenant,
                    projectId,
                    itemId,
                    id.toString());
            if (row == null
                    || !body.equals(row.body())
                    || !context.subject().issuer().equals(row.actorIssuer())
                    || !context.subject().subject().equals(row.actorSubject())) {
                throw new WorkItemConflictException();
            }
            return row;
        });
    }

    @Override
    public List<WorkItemComment> comments(TrustedRequestContext context, ProjectRef project, WorkItemId item) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query(
                SELECT_COMMENT + " ORDER BY created_at DESC,id DESC LIMIT 100",
                JdbcWorkItemCommentService::mapComment,
                project.tenantId().value(),
                project.localId(),
                item.value().toString());
    }

    @Override
    public WorkItemCommentPage commentPage(
            TrustedRequestContext context, ProjectRef project, WorkItemId item, UUID before, int limit) {
        if (limit < 1 || limit > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("invalid page size");
        }
        access.requireAccess(context, project, ProjectAction.VIEW);
        String tenant = project.tenantId().value();
        String projectId = project.localId();
        String itemId = item.value().toString();
        if (before != null) {
            Integer exists = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM work_item_comments WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? AND id=?",
                    Integer.class,
                    tenant,
                    projectId,
                    itemId,
                    before.toString());
            if (exists == null || exists != 1) {
                throw new IllegalArgumentException("invalid cursor");
            }
        }
        String position = before == null
                ? ""
                : " AND (created_at,id) < (SELECT created_at,id FROM work_item_comments"
                        + " WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? AND id=?)";
        Object[] args = before == null
                ? new Object[] {tenant, projectId, itemId, limit + 1}
                : new Object[] {tenant, projectId, itemId, tenant, projectId, itemId, before.toString(), limit + 1};
        var rows = jdbc.query(
                SELECT_COMMENT + position + " ORDER BY created_at DESC,id DESC LIMIT ?",
                JdbcWorkItemCommentService::mapComment,
                args);
        var selected = rows.subList(0, Math.min(limit, rows.size()));
        return new WorkItemCommentPage(
                selected, rows.size() > limit ? selected.getLast().id() : null);
    }

    private static WorkItemComment mapComment(ResultSet rs, int rowNum) throws SQLException {
        return new WorkItemComment(
                UUID.fromString(rs.getString(1)), rs.getString(2), rs.getString(3), rs.getString(4), utcInstant(rs, 5));
    }
}
