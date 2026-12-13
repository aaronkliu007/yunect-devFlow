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
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcTimeEntryService implements TimeEntryService {
    private final JdbcTemplate jdbc;
    private final ProjectAccessPort access;
    private final WorkItemQueryService items;
    private final TransactionTemplate transactions;
    private final TransactionTemplate readTransactions;
    public JdbcTimeEntryService(DataSource source, ProjectAccessPort access, WorkItemQueryService items) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(source));
        this.access = Objects.requireNonNull(access); this.items = Objects.requireNonNull(items);
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(source));
        this.readTransactions = new TransactionTemplate(new DataSourceTransactionManager(source));
        this.readTransactions.setReadOnly(true);
        this.readTransactions.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }
    @Override public PersonalProjectHints personalProjectHints(TrustedRequestContext context, List<ProjectRef> candidates) {
        Objects.requireNonNull(context); Objects.requireNonNull(candidates);
        if (!context.subject().active()) throw new SecurityException("inactive subject");
        if (candidates.size()>200 || candidates.stream().anyMatch(p->p==null || !p.tenantId().equals(context.tenantId()))
                || new java.util.HashSet<>(candidates).size()!=candidates.size()) throw new IllegalArgumentException("invalid project candidates");
        var actor=context.subject();
        if (!actor.issuer().equals(actor.issuer().strip()) || !actor.subject().equals(actor.subject().strip())) throw new SecurityException("identity cannot be normalized for filtering");
        if (candidates.isEmpty()) return new PersonalProjectHints(java.util.Set.of());
        access.requireAccessAll(context,candidates,ProjectAction.VIEW);
        var byId=new java.util.HashMap<String,ProjectRef>();var args=new java.util.ArrayList<Object>();
        args.add(context.tenantId().value());args.add(actor.issuer());args.add(actor.subject());
        for(var project:candidates){byId.put(project.localId(),project);args.add(project.localId());}
        // These additional predicates allow the prefix index to narrow candidates; the
        // binary comparisons above remain authoritative for identity and tenant isolation.
        args.add(context.tenantId().value());args.add(actor.issuer());args.add(actor.subject());
        var placeholders=String.join(",",java.util.Collections.nCopies(candidates.size(),"?"));
        var ids=jdbc.queryForList("SELECT DISTINCT project_id FROM time_entries WHERE BINARY tenant_id=BINARY ? AND BINARY actor_issuer=BINARY ? AND BINARY actor_subject=BINARY ? AND BINARY project_id IN ("+placeholders+") AND tenant_id=? AND actor_issuer=? AND actor_subject=?",String.class,args.toArray());
        var found=new java.util.HashSet<ProjectRef>();
        for(var id:ids){var project=byId.get(id);if(project==null)throw new IllegalStateException("unexpected project hint");access.requireAccess(context,project,ProjectAction.VIEW);found.add(project);}
        return new PersonalProjectHints(found);
    }
    @Override public TimeEntryView record(TrustedRequestContext context, ProjectRef project, TimeEntryCommand command) {
        Objects.requireNonNull(command);
        access.requireAccess(context, project, ProjectAction.LOG_TIME);
        items.get(context, project, command.workItemId());
        var key = key(context, project, command.id());
        return transactions.execute(tx -> {
        var policy=TimeActivityPolicy.lock(jdbc,project);
        access.requireAccess(context,project,ProjectAction.LOG_TIME);
        var existing = jdbc.query("SELECT entry_id,item_id,work_date,hours,activity,description,version,voided,original_work_date,original_hours,original_activity,original_description FROM time_entries WHERE entry_key=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY actor_issuer=BINARY ? AND BINARY actor_subject=BINARY ?",
                (rs,n) -> new Object[]{view(rs), rs.getDate(9).toLocalDate(), rs.getBigDecimal(10), rs.getString(11), rs.getString(12)}, key, project.tenantId().value(), project.localId(), context.subject().issuer(), context.subject().subject());
        if (!existing.isEmpty()) {
            if (existing.size()!=1) throw new TimeEntryConflictException();
            var row=existing.getFirst();var current=(TimeEntryView)row[0];
            if (!current.id().equals(command.id()) || !current.workItemId().equals(command.workItemId()) || !row[1].equals(command.workDate()) || ((java.math.BigDecimal)row[2]).compareTo(command.hours()) != 0 || !row[3].equals(command.activity()) || !row[4].equals(command.description())) throw new TimeEntryConflictException();
            return current;
        }
        JdbcTimePeriodLock.requireUnlocked(jdbc,project,command.workDate());
        TimeActivityPolicy.validate(jdbc,project,policy,command.activity());
        try {
            jdbc.update("INSERT INTO time_entries (entry_key,tenant_id,project_id,actor_issuer,actor_subject,entry_id,item_id,work_date,hours,activity,description,original_work_date,original_hours,original_activity,original_description,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                key, project.tenantId().value(), project.localId(), context.subject().issuer(), context.subject().subject(), command.id().toString(), command.workItemId().value().toString(), command.workDate(), command.hours(), command.activity(), command.description(), command.workDate(), command.hours(), command.activity(), command.description());
        } catch (DuplicateKeyException duplicate) {
            throw new TimeEntryConflictException();
        }
        return new TimeEntryView(command.id(), command.workItemId(), command.workDate(), command.hours().setScale(2), command.activity(), command.description(), 1, false);
        });
    }
    @Override public List<TimeEntryView> mine(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return jdbc.query("SELECT entry_id,item_id,work_date,hours,activity,description,version,voided FROM time_entries WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY actor_issuer=BINARY ? AND BINARY actor_subject=BINARY ? ORDER BY created_at DESC,entry_id DESC LIMIT 100",
            (rs,n) -> view(rs), project.tenantId().value(), project.localId(), context.subject().issuer(), context.subject().subject());
    }
    @Override public TimeEntryView correct(TrustedRequestContext context, ProjectRef project, UUID id, long expectedVersion, TimeEntryCorrection correction) {
        Objects.requireNonNull(correction);
        return change(context, project, id, context.subject().issuer(), context.subject().subject(), expectedVersion, correction, correction.reason(), false, false);
    }
    @Override public TimeEntryView voidEntry(TrustedRequestContext context, ProjectRef project, UUID id, long expectedVersion, String reason) {
        if (reason == null || reason.isBlank() || reason.strip().length() > 500) throw new IllegalArgumentException("void reason required");
        return change(context, project, id, context.subject().issuer(), context.subject().subject(), expectedVersion, null, reason.strip(), true, false);
    }
    @Override public TimeEntryView correctProject(TrustedRequestContext context, ProjectRef project, UUID id, String ownerIssuer, String ownerSubject, long expectedVersion, TimeEntryCorrection correction) {
        Objects.requireNonNull(correction);
        return change(context, project, id, ownerIssuer, ownerSubject, expectedVersion, correction, correction.reason(), false, true);
    }
    @Override public TimeEntryView voidProject(TrustedRequestContext context, ProjectRef project, UUID id, String ownerIssuer, String ownerSubject, long expectedVersion, String reason) {
        if (reason == null || reason.isBlank() || reason.strip().length() > 500) throw new IllegalArgumentException("void reason required");
        return change(context, project, id, ownerIssuer, ownerSubject, expectedVersion, null, reason.strip(), true, true);
    }
    @Override public TimeEntryView correctWithRequest(TrustedRequestContext c,ProjectRef p,UUID id,long version,TimeEntryCorrection edit,UUID requestId){return change(c,p,id,c.subject().issuer(),c.subject().subject(),version,Objects.requireNonNull(edit),edit.reason(),false,false,Objects.requireNonNull(requestId));}
    @Override public TimeEntryView voidWithRequest(TrustedRequestContext c,ProjectRef p,UUID id,long version,String reason,UUID requestId){if(reason==null||reason.isBlank()||reason.strip().length()>500)throw new IllegalArgumentException("void reason required");return change(c,p,id,c.subject().issuer(),c.subject().subject(),version,null,reason.strip(),true,false,Objects.requireNonNull(requestId));}
    @Override public TimeEntryView correctProjectWithRequest(TrustedRequestContext c,ProjectRef p,UUID id,String issuer,String subject,long version,TimeEntryCorrection edit,UUID requestId){return change(c,p,id,issuer,subject,version,Objects.requireNonNull(edit),edit.reason(),false,true,Objects.requireNonNull(requestId));}
    @Override public TimeEntryView voidProjectWithRequest(TrustedRequestContext c,ProjectRef p,UUID id,String issuer,String subject,long version,String reason,UUID requestId){if(reason==null||reason.isBlank()||reason.strip().length()>500)throw new IllegalArgumentException("void reason required");return change(c,p,id,issuer,subject,version,null,reason.strip(),true,true,Objects.requireNonNull(requestId));}
    private TimeEntryView change(TrustedRequestContext context, ProjectRef project, UUID id, String ownerIssuer, String ownerSubject, long expected, TimeEntryCorrection edit, String reason, boolean cancel, boolean managed) {
        return change(context,project,id,ownerIssuer,ownerSubject,expected,edit,reason,cancel,managed,null);
    }
    private TimeEntryView change(TrustedRequestContext context, ProjectRef project, UUID id, String ownerIssuer, String ownerSubject, long expected, TimeEntryCorrection edit, String reason, boolean cancel, boolean managed,UUID requestId) {
        Objects.requireNonNull(id); if (expected < 1) throw new IllegalArgumentException("version required");
        if (ownerIssuer == null || ownerIssuer.isBlank() || ownerSubject == null || ownerSubject.isBlank()) throw new IllegalArgumentException("owner required");
        access.requireAccess(context, project, managed ? ProjectAction.MANAGE_PROJECT_TIME : ProjectAction.LOG_TIME);
        if (managed) access.requireAccess(context, project, ProjectAction.VIEW_PROJECT_TIME);
        access.requireAccess(context, project, ProjectAction.VIEW);
        return transactions.execute(tx -> {
            var policy=TimeActivityPolicy.lock(jdbc,project);
            access.requireAccess(context, project, managed ? ProjectAction.MANAGE_PROJECT_TIME : ProjectAction.LOG_TIME);
            if (managed) access.requireAccess(context, project, ProjectAction.VIEW_PROJECT_TIME);
            String receiptKey=requestId==null?null:key(context,project,requestId);
            String fingerprint=requestId==null?null:digest(List.of(id.toString(),ownerIssuer,ownerSubject,Long.toString(expected),Boolean.toString(cancel),Boolean.toString(managed),reason,cancel?"":edit.workDate().toString(),cancel?"":edit.hours().stripTrailingZeros().toPlainString(),cancel?"":edit.activity(),cancel?"":edit.description()));
            if(receiptKey!=null){var receipts=jdbc.query("SELECT entry_id,item_id,work_date,hours,activity,description,version,voided,request_digest FROM time_change_receipts WHERE receipt_key=?",(rs,n)->new Object[]{view(rs),rs.getString(9)},receiptKey);if(!receipts.isEmpty()){var receipt=receipts.getFirst();if(!fingerprint.equals(receipt[1]))throw new TimeEntryConflictException();return (TimeEntryView)receipt[0];}}
            var previous = byOwner(project, id, ownerIssuer, ownerSubject, true);
            if (previous.voided() || previous.version() != expected) throw new TimeEntryConflictException();
            JdbcTimeApproval.requireEditable(jdbc,key(project,ownerIssuer,ownerSubject,id));
            JdbcTimePeriodLock.requireUnlocked(jdbc,project,previous.workDate());
            if(!cancel)JdbcTimePeriodLock.requireUnlocked(jdbc,project,edit.workDate());
            if (!cancel && !previous.activity().equals(edit.activity())) TimeActivityPolicy.validate(jdbc,project,policy,edit.activity());
            var next = cancel ? new TimeEntryView(id, previous.workItemId(), previous.workDate(), previous.hours(), previous.activity(), previous.description(), expected + 1, true)
                    : new TimeEntryView(id, previous.workItemId(), edit.workDate(), edit.hours().setScale(2), edit.activity(), edit.description(), expected + 1, false);
            var entryKey = key(project, ownerIssuer, ownerSubject, id);
            jdbc.update("UPDATE time_entries SET work_date=?,hours=?,activity=?,description=?,version=?,voided=? WHERE entry_key=?",
                    next.workDate(), next.hours(), next.activity(), next.description(), next.version(), next.voided(), entryKey);
            jdbc.update("INSERT INTO time_entry_history (entry_key,version,action,actor_issuer,actor_subject,reason,previous_date,previous_hours,previous_activity,previous_description,new_work_date,current_hours,current_activity,current_description,changed_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",
                    entryKey, next.version(), cancel ? "VOID" : "CORRECT", context.subject().issuer(), context.subject().subject(), reason,
                    previous.workDate(), previous.hours(), previous.activity(), previous.description(), next.workDate(), next.hours(), next.activity(), next.description());
            if(receiptKey!=null)jdbc.update("INSERT INTO time_change_receipts (receipt_key,request_digest,entry_id,item_id,work_date,hours,activity,description,version,voided) VALUES (?,?,?,?,?,?,?,?,?,?)",receiptKey,fingerprint,id.toString(),next.workItemId().value().toString(),next.workDate(),next.hours(),next.activity(),next.description(),next.version(),next.voided());
            return next;
        });
    }
    @Override public List<TimeEntryHistory> history(TrustedRequestContext context, ProjectRef project, UUID id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        own(context, project, id, false);
        return historyForKey(key(context,project,id));
    }
    @Override public List<TimeEntryHistory> projectHistory(TrustedRequestContext context, ProjectRef project, UUID id, String actorIssuer, String actorSubject) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        access.requireAccess(context, project, ProjectAction.VIEW_PROJECT_TIME);
        if (id == null || actorIssuer == null || actorIssuer.isBlank() || actorSubject == null || actorSubject.isBlank()) throw new IllegalArgumentException("entry and actor required");
        var entryKey = key(project,actorIssuer,actorSubject,id);
        Integer found = jdbc.queryForObject("SELECT COUNT(*) FROM time_entries WHERE entry_key=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY actor_issuer=BINARY ? AND BINARY actor_subject=BINARY ?", Integer.class,
            entryKey, project.tenantId().value(), project.localId(), actorIssuer, actorSubject);
        if (found == null || found != 1) throw new IllegalArgumentException("time entry not found");
        return historyForKey(entryKey);
    }
    private List<TimeEntryHistory> historyForKey(String entryKey) {
        return jdbc.query("SELECT version,action,actor_issuer,actor_subject,reason,previous_date,previous_hours,previous_activity,previous_description,new_work_date,current_hours,current_activity,current_description,changed_at FROM time_entry_history WHERE entry_key=? ORDER BY version",
            (rs,n) -> new TimeEntryHistory(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getDate(6).toLocalDate(),rs.getBigDecimal(7),rs.getString(8),rs.getString(9),rs.getDate(10).toLocalDate(),rs.getBigDecimal(11),rs.getString(12),rs.getString(13),rs.getTimestamp(14).toInstant()), entryKey);
    }
    private TimeEntryView own(TrustedRequestContext context, ProjectRef project, UUID id, boolean lock) {
        return byOwner(project, id, context.subject().issuer(), context.subject().subject(), lock);
    }
    private TimeEntryView byOwner(ProjectRef project, UUID id, String ownerIssuer, String ownerSubject, boolean lock) {
        var rows = jdbc.query("SELECT entry_id,item_id,work_date,hours,activity,description,version,voided FROM time_entries WHERE entry_key=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY actor_issuer=BINARY ? AND BINARY actor_subject=BINARY ?" + (lock ? " FOR UPDATE" : ""),
                (rs,n) -> view(rs), key(project,ownerIssuer,ownerSubject,id), project.tenantId().value(), project.localId(), ownerIssuer, ownerSubject);
        return rows.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("time entry not found"));
    }
    @Override public TimeEntryPage myPage(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter, String before, int limit) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        return page(context, project, filter, before, limit, true);
    }
    @Override public TimeEntryPage projectPage(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter, String before, int limit) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        access.requireAccess(context, project, ProjectAction.VIEW_PROJECT_TIME);
        return page(context, project, filter, before, limit, false);
    }
    private TimeEntryPage page(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter, String before, int limit, boolean mine) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        var args = new java.util.ArrayList<Object>(); var where = conditions(context, project, filter, mine, args);
        if (before != null) {
            if (!before.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("invalid cursor");
            var check = new java.util.ArrayList<Object>(args); check.add(before);
            var count = jdbc.queryForObject("SELECT COUNT(*) FROM time_entries WHERE " + where + " AND entry_key=?", Integer.class, check.toArray());
            if (count == null || count != 1) throw new IllegalArgumentException("invalid cursor");
            where += " AND (created_at,entry_key) < (SELECT created_at,entry_key FROM time_entries WHERE entry_key=?)";
            args.add(before);
        }
        args.add(limit + 1);
        record Row(ProjectTimeEntry entry, String cursor) {}
        var rows = jdbc.query("SELECT entry_id,item_id,work_date,hours,activity,description,version,voided,actor_issuer,actor_subject,entry_key FROM time_entries WHERE " + where + " ORDER BY created_at DESC,entry_key DESC LIMIT ?",
            (rs,n) -> new Row(new ProjectTimeEntry(view(rs),rs.getString(9),rs.getString(10)),rs.getString(11)), args.toArray());
        var selected = rows.subList(0, Math.min(limit, rows.size()));
        return new TimeEntryPage(selected.stream().map(Row::entry).toList(), rows.size() > limit ? selected.getLast().cursor() : null);
    }
    @Override public TimeEntrySummary summary(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        access.requireAccess(context, project, ProjectAction.VIEW_PROJECT_TIME);
        return readTransactions.execute(tx -> summarize(context, project, filter));
    }
    @Override public java.math.BigDecimal totalHours(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        access.requireAccess(context, project, ProjectAction.VIEW_PROJECT_TIME);
        var total = readTransactions.execute(tx -> {
            var args = new java.util.ArrayList<Object>();
            var where = conditions(context, project, filter, false, args) + " AND voided=FALSE";
            return jdbc.queryForObject("SELECT COALESCE(SUM(hours), 0) FROM time_entries WHERE " + where, java.math.BigDecimal.class, args.toArray());
        });
        access.requireAccess(context, project, ProjectAction.VIEW);
        access.requireAccess(context, project, ProjectAction.VIEW_PROJECT_TIME);
        return Objects.requireNonNull(total, "time total unavailable");
    }
    private TimeEntrySummary summarize(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter) {
        var args = new java.util.ArrayList<Object>(); var where = conditions(context, project, filter, false, args) + " AND voided=FALSE";
        var people = jdbc.query("SELECT BINARY actor_issuer, BINARY actor_subject, COUNT(*), SUM(hours) FROM time_entries WHERE " + where + " GROUP BY BINARY actor_issuer,BINARY actor_subject ORDER BY BINARY actor_issuer,BINARY actor_subject",
            (rs,n) -> new TimeEntrySummaryPerson(rs.getString(1),rs.getString(2),rs.getLong(3),rs.getBigDecimal(4)), args.toArray());
        var workItems = jdbc.query("SELECT item_id,COUNT(*),SUM(hours) FROM time_entries WHERE " + where + " GROUP BY item_id ORDER BY item_id",
            (rs,n) -> new TimeEntrySummaryItem(UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getBigDecimal(3)), args.toArray());
        var activities = jdbc.query("SELECT BINARY activity,COUNT(*),SUM(hours) FROM time_entries WHERE " + where + " GROUP BY BINARY activity ORDER BY BINARY activity",
            (rs,n) -> new TimeEntrySummaryActivity(rs.getString(1),rs.getLong(2),rs.getBigDecimal(3)), args.toArray());
        var total = people.stream().map(TimeEntrySummaryPerson::hours).reduce(new java.math.BigDecimal("0.00"), java.math.BigDecimal::add);
        return new TimeEntrySummary(people.stream().mapToLong(TimeEntrySummaryPerson::entryCount).sum(), total, people, workItems, activities);
    }
    private String conditions(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter, boolean mine, java.util.List<Object> args) {
        Objects.requireNonNull(filter); args.add(project.tenantId().value()); args.add(project.localId());
        var sql = new StringBuilder("BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?");
        if (mine) { sql.append(" AND BINARY actor_issuer=BINARY ? AND BINARY actor_subject=BINARY ?"); args.add(context.subject().issuer()); args.add(context.subject().subject()); }
        if (filter.from() != null) { sql.append(" AND work_date>=?"); args.add(filter.from()); }
        if (filter.to() != null) { sql.append(" AND work_date<=?"); args.add(filter.to()); }
        if (filter.workItemId() != null) { sql.append(" AND item_id=?"); args.add(filter.workItemId().toString()); }
        if (filter.actorIssuer() != null) { sql.append(" AND BINARY actor_issuer=BINARY ? AND BINARY actor_subject=BINARY ?"); args.add(filter.actorIssuer()); args.add(filter.actorSubject()); }
        if (filter.activity() != null) { sql.append(" AND BINARY activity=BINARY ?"); args.add(filter.activity()); }
        if (filter.activeOnly()) sql.append(" AND voided=FALSE");
        if (filter.voidedOnly()) sql.append(" AND voided=TRUE");
        return sql.toString();
    }
    private static TimeEntryView view(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new TimeEntryView(UUID.fromString(rs.getString(1)), new WorkItemId(UUID.fromString(rs.getString(2))), rs.getDate(3).toLocalDate(), rs.getBigDecimal(4), rs.getString(5), rs.getString(6), rs.getLong(7), rs.getBoolean(8));
    }
    private static String key(TrustedRequestContext context, ProjectRef project, UUID id) {
        return key(project, context.subject().issuer(), context.subject().subject(), id);
    }
    static String key(ProjectRef project, String issuer, String subject, UUID id) {
        return digest(List.of(project.tenantId().value(),project.localId(),issuer,subject,id.toString()));
    }
    private static String digest(List<String> values) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (String value : values) {
                var bytes = value.getBytes(StandardCharsets.UTF_8); digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array()); digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
