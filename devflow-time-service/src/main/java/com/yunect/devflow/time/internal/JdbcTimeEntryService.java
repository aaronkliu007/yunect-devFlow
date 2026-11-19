package com.yunect.devflow.time.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.time.api.*;
import com.yunect.devflow.workitem.api.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcTimeEntryService implements TimeEntryService {
    private final JdbcTemplate jdbc;
    private final ProjectAccessPort access;
    private final WorkItemQueryService items;
    public JdbcTimeEntryService(DataSource source, ProjectAccessPort access, WorkItemQueryService items) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(source));
        this.access = Objects.requireNonNull(access); this.items = Objects.requireNonNull(items);
    }
    @Override public TimeEntryView record(TrustedRequestContext context, ProjectRef project, TimeEntryCommand command) {
        Objects.requireNonNull(command);
        access.requireAccess(context, project, ProjectAction.LOG_TIME);
        items.get(context, project, command.workItemId());
        var key = key(context, project, command.id());
        try {
            jdbc.update("INSERT INTO time_entries (entry_key,tenant_id,project_id,actor_issuer,actor_subject,entry_id,item_id,work_date,hours,activity,description,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                key, project.tenantId().value(), project.localId(), context.subject().issuer(), context.subject().subject(), command.id().toString(), command.workItemId().value().toString(), command.workDate(), command.hours(), command.activity(), command.description());
        } catch (DuplicateKeyException duplicate) {
            var existing = jdbc.query("SELECT entry_id,item_id,work_date,hours,activity,description FROM time_entries WHERE entry_key=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY actor_issuer=BINARY ? AND BINARY actor_subject=BINARY ?",
                (rs,n) -> view(rs), key, project.tenantId().value(), project.localId(), context.subject().issuer(), context.subject().subject());
            if (existing.size() != 1 || !same(existing.getFirst(), command)) throw new TimeEntryConflictException();
            return existing.getFirst();
        }
        return new TimeEntryView(command.id(), command.workItemId(), command.workDate(), command.hours().setScale(2), command.activity(), command.description());
    }
    @Override public List<TimeEntryView> mine(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT entry_id,item_id,work_date,hours,activity,description FROM time_entries WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY actor_issuer=BINARY ? AND BINARY actor_subject=BINARY ? ORDER BY created_at DESC,entry_id DESC LIMIT 100",
            (rs,n) -> view(rs), project.tenantId().value(), project.localId(), context.subject().issuer(), context.subject().subject());
    }
    private static TimeEntryView view(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new TimeEntryView(UUID.fromString(rs.getString(1)), new WorkItemId(UUID.fromString(rs.getString(2))), rs.getDate(3).toLocalDate(), rs.getBigDecimal(4), rs.getString(5), rs.getString(6));
    }
    private static boolean same(TimeEntryView v, TimeEntryCommand c) {
        return v.id().equals(c.id()) && v.workItemId().equals(c.workItemId()) && v.workDate().equals(c.workDate()) && v.hours().compareTo(c.hours()) == 0 && v.activity().equals(c.activity()) && v.description().equals(c.description());
    }
    private static String key(TrustedRequestContext context, ProjectRef project, UUID id) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (String value : List.of(project.tenantId().value(), project.localId(), context.subject().issuer(), context.subject().subject(), id.toString())) {
                var bytes = value.getBytes(StandardCharsets.UTF_8); digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array()); digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
