package com.yunect.devflow.test.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.security.api.SubjectRef;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.sql.Timestamp;
import com.yunect.devflow.test.api.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class TestManagementService implements TestAssignmentQueryPort, TestReviewQueryPort, TestExecutionReadPort, TestCaseSearchPort {
    @FunctionalInterface public interface RequirementValidator { void validate(TrustedRequestContext actor, ProjectRef project, UUID id, long version); }
    private final JdbcTemplate jdbc; private final TransactionTemplate tx; private final ProjectAccessPort access; private final RequirementValidator requirements; private final ProjectSubjectEligibilityPort eligibility;
    public TestManagementService(DataSource ds, ProjectAccessPort access, RequirementValidator requirements) {
        this(ds, access, requirements, (subject, project) -> false);
    }
    public TestManagementService(DataSource ds, ProjectAccessPort access, RequirementValidator requirements, ProjectSubjectEligibilityPort eligibility) {
        this.jdbc = new JdbcTemplate(ds); this.tx = new TransactionTemplate(new DataSourceTransactionManager(ds)); this.access = Objects.requireNonNull(access); this.requirements = Objects.requireNonNull(requirements); this.eligibility = Objects.requireNonNull(eligibility);
    }
    private void authorize(TrustedRequestContext actor, ProjectRef project, ProjectAction action) { access.requireAccess(actor, project, ProjectAction.VIEW); if (action != ProjectAction.VIEW) access.requireAccess(actor, project, action); }
    private void validate(TrustedRequestContext actor, ProjectRef project, String title, String steps, String expected, UUID requirementId, Long requirementVersion) {
        if (title == null || title.isBlank() || title.length() > 255 || steps == null || steps.isBlank() || expected == null || expected.isBlank() || steps.getBytes(StandardCharsets.UTF_8).length > 262144 || expected.getBytes(StandardCharsets.UTF_8).length > 262144 || (requirementId == null) != (requirementVersion == null) || (requirementVersion != null && requirementVersion < 1)) throw new IllegalArgumentException("invalid test case");
        if (requirementId != null) requirements.validate(actor, project, requirementId, requirementVersion);
    }
    private void insert(TestCaseVersion value, TrustedRequestContext actor) {
        jdbc.update("INSERT INTO test_case_versions VALUES (?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", value.id().toString(), value.version(), value.title(), value.steps(), value.expected(), value.requirementId() == null ? null : value.requirementId().toString(), value.requirementVersion(), actor.subject().issuer(), actor.subject().subject());
    }
    public TestCaseVersion create(TrustedRequestContext actor, ProjectRef project, UUID id, String title, String steps, String expected, UUID requirementId, Long requirementVersion) {
        authorize(actor, project, ProjectAction.MANAGE_TEST_CASES); Objects.requireNonNull(id); validate(actor, project, title, steps, expected, requirementId, requirementVersion);
        var value = new TestCaseVersion(id, 1, title, steps, expected, requirementId, requirementVersion);
        try { return tx.execute(status -> { jdbc.update("INSERT INTO test_case_heads VALUES (?,?,?,?,?,?)", id.toString(), project.tenantId().value(), project.localId(), 1, actor.subject().issuer(), actor.subject().subject()); insert(value, actor); return value; }); }
        catch (DuplicateKeyException duplicate) {
            var creator = jdbc.query("SELECT creator_issuer,creator_subject FROM test_case_heads WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?", (rs,n) -> actor.subject().issuer().equals(rs.getString(1)) && actor.subject().subject().equals(rs.getString(2)), id.toString(), project.tenantId().value(), project.localId());
            if (creator.size() == 1 && creator.getFirst() && getUnchecked(project, id, 1).equals(value)) return value;
            throw new TestManagementConflictException();
        }
    }
    public TestCaseVersion revise(TrustedRequestContext actor, ProjectRef project, UUID id, long previous, String title, String steps, String expected, UUID requirementId, Long requirementVersion) {
        authorize(actor, project, ProjectAction.MANAGE_TEST_CASES); if (previous < 1 || previous == Long.MAX_VALUE) throw new IllegalArgumentException("invalid version"); validate(actor, project, title, steps, expected, requirementId, requirementVersion);
        var value = new TestCaseVersion(id, Math.addExact(previous, 1), title, steps, expected, requirementId, requirementVersion);
        return tx.execute(status -> { int updated = jdbc.update("UPDATE test_case_heads SET current_version=? WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND current_version=?", value.version(), id.toString(), project.tenantId().value(), project.localId(), previous); if (updated != 1) throw new TestManagementConflictException(); insert(value, actor); return value; });
    }
    private TestCaseVersion getUnchecked(ProjectRef project, UUID id, long version) {
        return jdbc.query("SELECT v.title,v.steps,v.expected,v.requirement_id,v.requirement_version FROM test_case_versions v JOIN test_case_heads h ON h.id=v.case_id WHERE h.id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND v.version=?", (rs,n) -> new TestCaseVersion(id, version, rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4) == null ? null : UUID.fromString(rs.getString(4)), (Long) rs.getObject(5)), id.toString(), project.tenantId().value(), project.localId(), version).stream().findFirst().orElseThrow(() -> new IllegalArgumentException("test case version not found"));
    }
    public TestCaseVersion get(TrustedRequestContext actor, ProjectRef project, UUID id, long version) { authorize(actor, project, ProjectAction.VIEW); return getUnchecked(project, id, version); }
    public TestCaseVersion current(TrustedRequestContext actor, ProjectRef project, UUID id) {
        authorize(actor,project,ProjectAction.VIEW);
        var versions=jdbc.query("SELECT current_version FROM test_case_heads WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?", (rs,n)->rs.getLong(1),id.toString(),project.tenantId().value(),project.localId());
        if (versions.isEmpty()) throw new IllegalArgumentException("test case not found");
        return getUnchecked(project,id,versions.getFirst());
    }
    public List<TestCaseVersion> list(TrustedRequestContext actor, ProjectRef project) {
        authorize(actor, project, ProjectAction.VIEW);
        return jdbc.query("SELECT h.id,h.current_version,v.title,v.steps,v.expected,v.requirement_id,v.requirement_version FROM test_case_heads h JOIN test_case_versions v ON v.case_id=h.id AND v.version=h.current_version WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? ORDER BY h.id LIMIT 100", (rs,n) -> new TestCaseVersion(UUID.fromString(rs.getString(1)), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6) == null ? null : UUID.fromString(rs.getString(6)), (Long) rs.getObject(7)), project.tenantId().value(), project.localId());
    }
    public TestCasePage page(TrustedRequestContext actor, ProjectRef project, UUID after, int limit) {
        authorize(actor, project, ProjectAction.VIEW);
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        var rows = jdbc.query("SELECT h.id,h.current_version,v.title,v.steps,v.expected,v.requirement_id,v.requirement_version FROM test_case_heads h JOIN test_case_versions v ON v.case_id=h.id AND v.version=h.current_version WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND (? IS NULL OR h.id>?) ORDER BY h.id LIMIT ?", (rs,n) -> new TestCaseVersion(UUID.fromString(rs.getString(1)), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6) == null ? null : UUID.fromString(rs.getString(6)), (Long) rs.getObject(7)), project.tenantId().value(), project.localId(), after == null ? null : after.toString(), after == null ? null : after.toString(), limit + 1);
        boolean more = rows.size() > limit;
        var items = more ? rows.subList(0, limit) : rows;
        return new TestCasePage(items, more ? items.getLast().id() : null);
    }
    @Override public TestCaseSearchPort.Page searchCases(TrustedRequestContext actor,ProjectRef project,UUID after,int limit,String keyword) {
        authorize(actor,project,ProjectAction.VIEW);if(limit<1 || limit>100 || keyword==null || keyword.isBlank() || keyword.strip().length()>120)throw new IllegalArgumentException("invalid search");var query=keyword.strip();
        var rows=jdbc.query("SELECT h.id,h.current_version,v.title FROM test_case_heads h JOIN test_case_versions v ON v.case_id=h.id AND v.version=h.current_version WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND (? IS NULL OR h.id>?) AND INSTR(v.title,?)>0 ORDER BY h.id LIMIT ?",(rs,n)->new TestCaseSearchPort.Hit(UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3)),project.tenantId().value(),project.localId(),after==null?null:after.toString(),after==null?null:after.toString(),query,limit+1);
        boolean more=rows.size()>limit;var items=more?rows.subList(0,limit):rows;return new TestCaseSearchPort.Page(items,more?items.getLast().id():null);
    }
    private static String executionDateFilter(LocalDate from, LocalDate to, List<Object> args) {
        if ((from != null && from.getYear() < 1000) || (to != null && (to.getYear() < 1000 || to.getYear() > 9998)) || (from != null && from.getYear() > 9999) || (from != null && to != null && from.isAfter(to))) throw new IllegalArgumentException("invalid execution date range");
        var sql=new StringBuilder();
        if(from!=null){sql.append(" AND e.executed_at>=?");args.add(Timestamp.valueOf(from.atStartOfDay()));}
        if(to!=null){sql.append(" AND e.executed_at<?");args.add(Timestamp.valueOf(to.plusDays(1).atStartOfDay()));}
        return sql.toString();
    }
    public Map<String,Long> executionCounts(TrustedRequestContext actor, ProjectRef project) { return executionCounts(actor,project,null,null); }
    public Map<String,Long> executionCounts(TrustedRequestContext actor, ProjectRef project, LocalDate from, LocalDate to) { return executionCounts(actor,project,from,to,null); }
    private String executionPlanFilter(ProjectRef project, UUID planId, List<Object> args) {
        if(planId==null)return "";
        planUnchecked(project,planId,false);args.add(planId.toString());
        return " AND EXISTS (SELECT 1 FROM test_assignment_execution_links el JOIN test_plan_assignment_links pl ON pl.assignment_id=el.assignment_id WHERE el.execution_id=e.id AND pl.plan_id=?)";
    }
    public Map<String,Long> executionCounts(TrustedRequestContext actor, ProjectRef project, LocalDate from, LocalDate to, UUID planId) {
        authorize(actor,project,ProjectAction.VIEW); var counts=new LinkedHashMap<String,Long>();
        var args=new ArrayList<Object>(List.of(project.tenantId().value(),project.localId()));var dateFilter=executionDateFilter(from,to,args)+executionPlanFilter(project,planId,args);
        jdbc.query("SELECT CASE WHEN e.result IN ('PASS','FAIL','BLOCKED','SKIPPED') THEN e.result ELSE 'UNKNOWN' END AS bucket,COUNT(*) FROM test_executions e JOIN test_case_heads h ON h.id=e.case_id WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ?"+dateFilter+" GROUP BY bucket",rs->{counts.put(rs.getString(1),rs.getLong(2));},args.toArray()); return Collections.unmodifiableMap(counts);
    }
    public record ProjectExecution(UUID id,UUID caseId,long caseVersion,String caseTitle,String result,LocalDateTime executedAt) {}
    public TestHistoryPage<ProjectExecution> projectExecutions(TrustedRequestContext actor,ProjectRef project,String result,String before,int limit) { return projectExecutions(actor,project,result,before,limit,null,null); }
    public TestHistoryPage<ProjectExecution> projectExecutions(TrustedRequestContext actor,ProjectRef project,String result,String before,int limit,LocalDate from,LocalDate to) { return projectExecutions(actor,project,result,before,limit,from,to,null); }
    public TestHistoryPage<ProjectExecution> projectExecutions(TrustedRequestContext actor,ProjectRef project,String result,String before,int limit,LocalDate from,LocalDate to,UUID planId) {
        authorize(actor,project,ProjectAction.VIEW);if(result==null || !Set.of("ALL","PASS","FAIL","BLOCKED","SKIPPED","UNKNOWN").contains(result) || limit<1 || limit>100)throw new IllegalArgumentException("invalid execution filter");
        var cursor=HistoryCursor.parse(before);String match=" AND (?='ALL' OR (?='UNKNOWN' AND e.result NOT IN ('PASS','FAIL','BLOCKED','SKIPPED')) OR e.result=?)";
        var tenant=project.tenantId().value();var projectId=project.localId();
        var args=new ArrayList<Object>(List.of(tenant,projectId,result,result,result));var dateFilter=executionDateFilter(from,to,args)+executionPlanFilter(project,planId,args);
        if(cursor!=null){var cursorArgs=new ArrayList<>(args);cursorArgs.add(cursor.id().toString());cursorArgs.add(Timestamp.valueOf(cursor.time()));var exists=jdbc.queryForObject("SELECT COUNT(*) FROM test_executions e JOIN test_case_heads h ON h.id=e.case_id WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ?"+match+dateFilter+" AND e.id=? AND e.executed_at=?",Long.class,cursorArgs.toArray());if(exists==null || exists!=1)throw new IllegalArgumentException("invalid cursor");}
        var at=cursor==null?null:Timestamp.valueOf(cursor.time());var id=cursor==null?null:cursor.id().toString();
        Collections.addAll(args,at,at,at,id,limit+1);
        var rows=jdbc.query("SELECT e.id,e.case_id,e.case_version,v.title,e.result,e.executed_at FROM test_executions e JOIN test_case_heads h ON h.id=e.case_id JOIN test_case_versions v ON v.case_id=e.case_id AND v.version=e.case_version WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ?"+match+dateFilter+" AND (? IS NULL OR e.executed_at<? OR (e.executed_at=? AND e.id<?)) ORDER BY e.executed_at DESC,e.id DESC LIMIT ?",(rs,n)->{var run=UUID.fromString(rs.getString(1));var time=rs.getTimestamp(6).toLocalDateTime();return new HistoryRow<>(new ProjectExecution(run,UUID.fromString(rs.getString(2)),rs.getLong(3),rs.getString(4),rs.getString(5),time),new HistoryCursor(time,run));},args.toArray());return historyPage(rows,limit);
    }
    public TestExecution execute(TrustedRequestContext actor, ProjectRef project, UUID id, UUID executionId, long version, String result, String notes) {
        authorize(actor, project, ProjectAction.EXECUTE_TESTS); Objects.requireNonNull(executionId);
        if (version < 1 || result == null || !Set.of("PASS", "FAIL", "BLOCKED", "SKIPPED").contains(result) || notes == null || notes.getBytes(StandardCharsets.UTF_8).length > 65536 || (!result.equals("PASS") && notes.isBlank())) throw new IllegalArgumentException("invalid test execution");
        getUnchecked(project, id, version);
        try { jdbc.update("INSERT INTO test_executions VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", executionId.toString(), id.toString(), version, result, notes, actor.subject().issuer(), actor.subject().subject()); }
        catch (DuplicateKeyException ignored) { /* compare the recorded request below */ }
        var recorded = execution(project, id, executionId);
        if (recorded.caseVersion() != version || !recorded.result().equals(result) || !recorded.notes().equals(notes) || !recorded.actorIssuer().equals(actor.subject().issuer()) || !recorded.actorSubject().equals(actor.subject().subject())) throw new TestManagementConflictException();
        return recorded;
    }
    private TestExecution execution(ProjectRef project, UUID id, UUID run) {
        return jdbc.query("SELECT e.case_version,e.result,e.notes,e.actor_issuer,e.actor_subject,e.executed_at FROM test_executions e JOIN test_case_heads h ON h.id=e.case_id WHERE e.id=? AND e.case_id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ?", (rs,n) -> new TestExecution(run, id, rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toLocalDateTime()), run.toString(), id.toString(), project.tenantId().value(), project.localId()).stream().findFirst().orElseThrow(TestManagementConflictException::new);
    }
    public TestExecution getExecution(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID run){authorize(actor,project,ProjectAction.VIEW);return execution(project,caseId,run);}
    public List<TestExecution> executions(TrustedRequestContext actor, ProjectRef project, UUID id) {
        authorize(actor, project, ProjectAction.VIEW);
        return jdbc.query("SELECT e.id,e.case_version,e.result,e.notes,e.actor_issuer,e.actor_subject,e.executed_at FROM test_executions e JOIN test_case_heads h ON h.id=e.case_id WHERE e.case_id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? ORDER BY e.executed_at DESC,e.id DESC LIMIT 100", (rs,n) -> new TestExecution(UUID.fromString(rs.getString(1)), id, rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toLocalDateTime()), id.toString(), project.tenantId().value(), project.localId());
    }
    private record HistoryCursor(LocalDateTime time, UUID id) {
        static HistoryCursor parse(String value) {
            if (value == null) return null;
            try { var parts=value.split("\\|",-1); if (parts.length!=2) throw new IllegalArgumentException(); return new HistoryCursor(LocalDateTime.parse(parts[0]),UUID.fromString(parts[1])); }
            catch (RuntimeException invalid) { throw new IllegalArgumentException("invalid history cursor",invalid); }
        }
        @Override public String toString() { return time.toString()+"|"+id; }
    }
    private record HistoryRow<T>(T item, HistoryCursor cursor) {}
    private static <T> TestHistoryPage<T> historyPage(List<HistoryRow<T>> rows, int limit) {
        boolean more=rows.size()>limit; var selected=more ? rows.subList(0,limit) : rows;
        return new TestHistoryPage<>(selected.stream().map(HistoryRow::item).toList(),more ? selected.getLast().cursor().toString() : null);
    }
    public TestHistoryPage<TestExecution> executionPage(TrustedRequestContext actor, ProjectRef project, UUID id, String before, int limit) {
        authorize(actor,project,ProjectAction.VIEW); if (limit<1 || limit>100) throw new IllegalArgumentException("invalid page size");
        var c=HistoryCursor.parse(before); var time=c==null ? null : Timestamp.valueOf(c.time()); var cursorId=c==null ? null : c.id().toString();
        var rows=jdbc.query("SELECT e.id,e.case_version,e.result,e.notes,e.actor_issuer,e.actor_subject,e.executed_at FROM test_executions e JOIN test_case_heads h ON h.id=e.case_id WHERE e.case_id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND (? IS NULL OR e.executed_at<? OR (e.executed_at=? AND e.id<?)) ORDER BY e.executed_at DESC,e.id DESC LIMIT ?", (rs,n) -> { var runId=UUID.fromString(rs.getString(1)); var at=rs.getTimestamp(7).toLocalDateTime(); return new HistoryRow<>(new TestExecution(runId,id,rs.getLong(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),at),new HistoryCursor(at,runId)); },id.toString(),project.tenantId().value(),project.localId(),time,time,time,cursorId,limit+1);
        return historyPage(rows,limit);
    }
    public TestHistoryPage<TestAssignment> assignmentPage(TrustedRequestContext actor, ProjectRef project, UUID caseId, String before, int limit) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); if (limit<1 || limit>100) throw new IllegalArgumentException("invalid page size");
        var c=HistoryCursor.parse(before); var time=c==null ? null : Timestamp.valueOf(c.time()); var cursorId=c==null ? null : c.id().toString();
        var rows=jdbc.query("SELECT a.id,a.case_version,v.title,a.assignee_issuer,a.assignee_subject,a.due_date,a.status,a.execution_id,e.result,a.created_at FROM test_assignments a JOIN test_case_heads h ON h.id=a.case_id JOIN test_case_versions v ON v.case_id=a.case_id AND v.version=a.case_version LEFT JOIN test_executions e ON e.id=a.execution_id WHERE a.case_id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND (? IS NULL OR a.created_at<? OR (a.created_at=? AND a.id<?)) ORDER BY a.created_at DESC,a.id DESC LIMIT ?", (rs,n) -> { var assignmentId=UUID.fromString(rs.getString(1)); var at=rs.getTimestamp(10).toLocalDateTime(); return new HistoryRow<>(new TestAssignment(assignmentId,caseId,rs.getLong(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getObject(6,LocalDate.class),rs.getString(7),rs.getString(8)==null ? null : UUID.fromString(rs.getString(8)),rs.getString(9)),new HistoryCursor(at,assignmentId)); },caseId.toString(),project.tenantId().value(),project.localId(),time,time,time,cursorId,limit+1);
        return historyPage(rows,limit);
    }
    private TestAssignment assignment(ProjectRef project, UUID id, boolean lock) {
        String sql = "SELECT a.case_id,a.case_version,v.title,a.assignee_issuer,a.assignee_subject,a.due_date,a.status,a.execution_id,e.result,CASE WHEN a.status='PENDING' AND e.result='BLOCKED' THEN CASE WHEN CHAR_LENGTH(e.notes)>512 THEN CONCAT(LEFT(e.notes,512),'…（完整说明请查看执行详情）') ELSE e.notes END ELSE NULL END FROM test_assignments a JOIN test_case_heads h ON h.id=a.case_id JOIN test_case_versions v ON v.case_id=a.case_id AND v.version=a.case_version LEFT JOIN test_executions e ON e.id=a.execution_id WHERE a.id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ?" + (lock ? " FOR UPDATE" : "");
        return jdbc.query(sql, (rs,n) -> new TestAssignment(id, UUID.fromString(rs.getString(1)), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, LocalDate.class), rs.getString(7), rs.getString(8) == null ? null : UUID.fromString(rs.getString(8)), rs.getString(9),rs.getString(10)), id.toString(), project.tenantId().value(), project.localId()).stream().findFirst().orElseThrow(TestManagementConflictException::new);
    }
    public TestAssignment assign(TrustedRequestContext actor, ProjectRef project, UUID caseId, UUID assignmentId, long version, SubjectRef target, LocalDate dueDate) {
        authorize(actor, project, ProjectAction.MANAGE_TEST_CASES);
        if (assignmentId == null || caseId == null || target == null || !target.active() || version < 1 || !eligibility.canPerform(target, project, ProjectAction.EXECUTE_TESTS)) throw new IllegalArgumentException("invalid assignee");
        getUnchecked(project, caseId, version);
        try { return tx.execute(status -> {
            authorize(actor, project, ProjectAction.MANAGE_TEST_CASES);
            if (!eligibility.canPerform(target, project, ProjectAction.EXECUTE_TESTS)) throw new IllegalArgumentException("invalid assignee");
            jdbc.update("INSERT INTO test_assignments VALUES (?,?,?,?,?,?,?,?,?,NULL,UTC_TIMESTAMP(6))", assignmentId.toString(), caseId.toString(), version, target.issuer(), target.subject(), actor.subject().issuer(), actor.subject().subject(), dueDate, "PENDING");
            return assignment(project, assignmentId, false);
        }); }
        catch (DuplicateKeyException duplicate) {
            authorize(actor, project, ProjectAction.MANAGE_TEST_CASES);
            if (!eligibility.canPerform(target, project, ProjectAction.EXECUTE_TESTS)) throw new IllegalArgumentException("invalid assignee");
            var sameCreator = jdbc.query("SELECT assigner_issuer,assigner_subject FROM test_assignments WHERE id=?", (rs,n) -> actor.subject().issuer().equals(rs.getString(1)) && actor.subject().subject().equals(rs.getString(2)), assignmentId.toString());
            var existing = assignment(project, assignmentId, false);
            if (sameCreator.size()!=1 || !sameCreator.getFirst() || !existing.caseId().equals(caseId) || existing.caseVersion()!=version || !existing.assigneeIssuer().equals(target.issuer()) || !existing.assigneeSubject().equals(target.subject()) || !Objects.equals(existing.dueDate(), dueDate)) throw new TestManagementConflictException();
            return existing;
        }
    }
    public List<TestAssignment> assignBatch(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID requestId,long version,List<SubjectRef> targets,LocalDate dueDate){
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES);if(caseId==null || requestId==null || version<1 || targets==null || targets.isEmpty() || targets.size()>50 || targets.stream().anyMatch(t->t==null || !t.active()) || new HashSet<>(targets).size()!=targets.size())throw new IllegalArgumentException("invalid assignment batch");
        var payload=new StringBuilder();for(var target:targets)for(var value:List.of(target.issuer(),target.subject()))payload.append(value.length()).append(':').append(value);payload.append('|').append(dueDate==null?"":dueDate.toString());final String hash;try{hash=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(payload.toString().getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
        try{return tx.execute(status->{authorize(actor,project,ProjectAction.MANAGE_TEST_CASES);var heads=jdbc.query("SELECT id FROM test_case_heads WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? FOR UPDATE",(r,n)->r.getString(1),caseId.toString(),project.tenantId().value(),project.localId());if(heads.size()!=1)throw new TestManagementConflictException();getUnchecked(project,caseId,version);var previous=jdbc.query("SELECT case_id,case_version,actor_issuer,actor_subject,payload_hash FROM test_case_batch_assignments WHERE request_id=? FOR UPDATE",(r,n)->new Object[]{r.getString(1),r.getLong(2),r.getString(3),r.getString(4),r.getString(5)},requestId.toString());
            if(!previous.isEmpty()){var row=previous.getFirst();if(!row[0].equals(caseId.toString()) || !row[1].equals(version) || !row[2].equals(actor.subject().issuer()) || !row[3].equals(actor.subject().subject()) || !row[4].equals(hash))throw new TestManagementConflictException();var result=new ArrayList<TestAssignment>();for(int i=0;i<targets.size();i++)result.add(assignment(project,UUID.nameUUIDFromBytes(("test-case-batch:"+requestId+":"+i).getBytes(StandardCharsets.UTF_8)),false));return List.copyOf(result);}
            for(var target:targets)if(!eligibility.canPerform(target,project,ProjectAction.EXECUTE_TESTS))throw new IllegalArgumentException("invalid assignee");
            jdbc.update("INSERT INTO test_case_batch_assignments VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6))",requestId.toString(),caseId.toString(),version,actor.subject().issuer(),actor.subject().subject(),hash);var result=new ArrayList<TestAssignment>();for(int i=0;i<targets.size();i++)result.add(assign(actor,project,caseId,UUID.nameUUIDFromBytes(("test-case-batch:"+requestId+":"+i).getBytes(StandardCharsets.UTF_8)),version,targets.get(i),dueDate));return List.copyOf(result);
        });}catch(DuplicateKeyException duplicate){throw new TestManagementConflictException();}
    }
    public List<TestAssignment> assignments(TrustedRequestContext actor, ProjectRef project, UUID caseId) {
        authorize(actor, project, ProjectAction.MANAGE_TEST_CASES);
        return jdbc.query("SELECT a.id,a.case_version,v.title,a.assignee_issuer,a.assignee_subject,a.due_date,a.status,a.execution_id,e.result FROM test_assignments a JOIN test_case_heads h ON h.id=a.case_id JOIN test_case_versions v ON v.case_id=a.case_id AND v.version=a.case_version LEFT JOIN test_executions e ON e.id=a.execution_id WHERE a.case_id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? ORDER BY a.created_at DESC,a.id DESC LIMIT 101", (rs,n) -> new TestAssignment(UUID.fromString(rs.getString(1)), caseId, rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, LocalDate.class), rs.getString(7), rs.getString(8) == null ? null : UUID.fromString(rs.getString(8)), rs.getString(9)), caseId.toString(), project.tenantId().value(), project.localId());
    }
    @Override public List<TestAssignment> myAssignments(TrustedRequestContext actor, ProjectRef project) {
        authorize(actor, project, ProjectAction.EXECUTE_TESTS);
        return jdbc.query("SELECT a.id,a.case_id,a.case_version,v.title,a.assignee_issuer,a.assignee_subject,a.due_date,a.status,a.execution_id,e.result,CASE WHEN a.status='PENDING' AND e.result='BLOCKED' THEN CASE WHEN CHAR_LENGTH(e.notes)>512 THEN CONCAT(LEFT(e.notes,512),'…（完整说明请查看执行详情）') ELSE e.notes END ELSE NULL END FROM test_assignments a JOIN test_case_heads h ON h.id=a.case_id JOIN test_case_versions v ON v.case_id=a.case_id AND v.version=a.case_version LEFT JOIN test_executions e ON e.id=a.execution_id WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND BINARY a.assignee_issuer=BINARY ? AND BINARY a.assignee_subject=BINARY ? AND a.status='PENDING' ORDER BY a.id LIMIT 101", (rs,n) -> new TestAssignment(UUID.fromString(rs.getString(1)), UUID.fromString(rs.getString(2)), rs.getLong(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class), rs.getString(8), rs.getString(9) == null ? null : UUID.fromString(rs.getString(9)), rs.getString(10),rs.getString(11)), project.tenantId().value(), project.localId(), actor.subject().issuer(), actor.subject().subject());
    }
    @Override public TestAssignmentPage myAssignmentsPage(TrustedRequestContext actor, ProjectRef project, UUID after, int limit) {
        authorize(actor, project, ProjectAction.EXECUTE_TESTS);
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid page size");
        var rows = jdbc.query("SELECT a.id,a.case_id,a.case_version,v.title,a.assignee_issuer,a.assignee_subject,a.due_date,a.status,a.execution_id,e.result,CASE WHEN a.status='PENDING' AND e.result='BLOCKED' THEN CASE WHEN CHAR_LENGTH(e.notes)>512 THEN CONCAT(LEFT(e.notes,512),'…（完整说明请查看执行详情）') ELSE e.notes END ELSE NULL END FROM test_assignments a JOIN test_case_heads h ON h.id=a.case_id JOIN test_case_versions v ON v.case_id=a.case_id AND v.version=a.case_version LEFT JOIN test_executions e ON e.id=a.execution_id WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND BINARY a.assignee_issuer=BINARY ? AND BINARY a.assignee_subject=BINARY ? AND a.status='PENDING' AND (? IS NULL OR a.id>?) ORDER BY a.id LIMIT ?", (rs,n) -> new TestAssignment(UUID.fromString(rs.getString(1)), UUID.fromString(rs.getString(2)), rs.getLong(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class), rs.getString(8), rs.getString(9) == null ? null : UUID.fromString(rs.getString(9)), rs.getString(10),rs.getString(11)), project.tenantId().value(), project.localId(), actor.subject().issuer(), actor.subject().subject(), after == null ? null : after.toString(), after == null ? null : after.toString(), limit + 1);
        boolean more=rows.size()>limit; var items=more ? rows.subList(0,limit) : rows;
        return new TestAssignmentPage(items,more ? items.getLast().id() : null);
    }
    public TestAssignment myAssignment(TrustedRequestContext actor, ProjectRef project, UUID id) {
        authorize(actor, project, ProjectAction.EXECUTE_TESTS);
        var value=assignment(project,id,false);
        if (!value.assigneeIssuer().equals(actor.subject().issuer()) || !value.assigneeSubject().equals(actor.subject().subject()) || !value.status().equals("PENDING")) throw new ProjectAccessDeniedException("assignment unavailable");
        return value;
    }
    private TestPlan planUnchecked(ProjectRef project, UUID id, boolean lock) {
        return jdbc.query("SELECT title,status,version FROM test_plans WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?"+(lock ? " FOR UPDATE" : ""), (rs,n)->new TestPlan(id,rs.getString(1),rs.getString(2),rs.getLong(3)),id.toString(),project.tenantId().value(),project.localId()).stream().findFirst().orElseThrow(TestManagementConflictException::new);
    }
    public TestPlan createPlan(TrustedRequestContext actor, ProjectRef project, UUID id, String title) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); if (id==null || title==null || title.isBlank() || title.length()>255) throw new IllegalArgumentException("invalid plan");
        String name=title.trim();
        try { jdbc.update("INSERT INTO test_plans VALUES (?,?,?,?,'DRAFT',1,?,?)",id.toString(),project.tenantId().value(),project.localId(),name,actor.subject().issuer(),actor.subject().subject()); }
        catch (DuplicateKeyException duplicate) {
            var owner=jdbc.query("SELECT creator_issuer,creator_subject FROM test_plans WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",(rs,n)->actor.subject().issuer().equals(rs.getString(1)) && actor.subject().subject().equals(rs.getString(2)),id.toString(),project.tenantId().value(),project.localId());
            if (owner.size()!=1 || !owner.getFirst() || !planUnchecked(project,id,false).title().equals(name)) throw new TestManagementConflictException();
        }
        return planUnchecked(project,id,false);
    }
    public TestPlanPage plans(TrustedRequestContext actor, ProjectRef project, UUID after, int limit) {
        authorize(actor,project,ProjectAction.VIEW); if(limit<1 || limit>100) throw new IllegalArgumentException("invalid page size");
        var rows=jdbc.query("SELECT id,title,status,version FROM test_plans WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND (? IS NULL OR id>?) ORDER BY id LIMIT ?",(rs,n)->new TestPlan(UUID.fromString(rs.getString(1)),rs.getString(2),rs.getString(3),rs.getLong(4)),project.tenantId().value(),project.localId(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
        boolean more=rows.size()>limit; var selected=more ? rows.subList(0,limit) : rows; return new TestPlanPage(selected,more ? selected.getLast().id() : null);
    }
    public List<TestPlan> listPlans(TrustedRequestContext actor, ProjectRef project) { return plans(actor,project,null,100).items(); }
    public TestPlan plan(TrustedRequestContext actor, ProjectRef project, UUID id) { authorize(actor,project,ProjectAction.VIEW); return planUnchecked(project,id,false); }
    public List<TestPlanItem> planCases(TrustedRequestContext actor, ProjectRef project, UUID id) {
        authorize(actor,project,ProjectAction.VIEW); planUnchecked(project,id,false);
        return jdbc.query("SELECT i.case_id,i.case_version,v.title FROM test_plan_cases i JOIN test_case_versions v ON v.case_id=i.case_id AND v.version=i.case_version WHERE i.plan_id=? ORDER BY i.case_id",(rs,n)->new TestPlanItem(UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3)),id.toString());
    }
    public List<TestAssignment> planAssignments(TrustedRequestContext actor, ProjectRef project, UUID id) { return planAssignmentsPage(actor,project,id,null,100).items(); }
    public TestAssignmentPage planAssignmentsPage(TrustedRequestContext actor, ProjectRef project, UUID id, UUID after, int limit) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); planUnchecked(project,id,false); if(limit<1 || limit>100) throw new IllegalArgumentException("invalid page size");
        var rows=jdbc.query("SELECT a.id,a.case_id,a.case_version,v.title,a.assignee_issuer,a.assignee_subject,a.due_date,a.status,a.execution_id,e.result FROM test_plan_assignment_links l JOIN test_assignments a ON a.id=l.assignment_id JOIN test_case_versions v ON v.case_id=a.case_id AND v.version=a.case_version LEFT JOIN test_executions e ON e.id=a.execution_id WHERE l.plan_id=? AND (? IS NULL OR a.id>?) ORDER BY a.id LIMIT ?",(rs,n)->new TestAssignment(UUID.fromString(rs.getString(1)),UUID.fromString(rs.getString(2)),rs.getLong(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getObject(7,LocalDate.class),rs.getString(8),rs.getString(9)==null ? null : UUID.fromString(rs.getString(9)),rs.getString(10)),id.toString(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
        boolean more=rows.size()>limit; var selected=more ? rows.subList(0,limit) : rows; return new TestAssignmentPage(selected,more ? selected.getLast().id() : null);
    }
    public TestPlan addPlanCase(TrustedRequestContext actor, ProjectRef project, UUID id, UUID caseId, long caseVersion, long expectedVersion) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); if(id==null || caseId==null || caseVersion<1 || expectedVersion<1) throw new IllegalArgumentException("invalid plan case");
        try { return tx.execute(status->{
            authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); var plan=planUnchecked(project,id,true);
            if (!plan.status().equals("DRAFT") || plan.version()!=expectedVersion) throw new TestManagementConflictException();
            getUnchecked(project,caseId,caseVersion);
            if (jdbc.queryForObject("SELECT COUNT(*) FROM test_plan_cases WHERE plan_id=?",Integer.class,id.toString())>=100) throw new IllegalArgumentException("plan case limit exceeded");
            jdbc.update("INSERT INTO test_plan_cases VALUES (?,?,?)",id.toString(),caseId.toString(),caseVersion);
            jdbc.update("UPDATE test_plans SET version=version+1 WHERE id=?",id.toString()); return planUnchecked(project,id,false);
        }); } catch (DuplicateKeyException duplicate) { throw new TestManagementConflictException(); }
    }
    public TestPlan removePlanCase(TrustedRequestContext actor, ProjectRef project, UUID id, UUID caseId, long expectedVersion) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); if(id==null || caseId==null || expectedVersion<1) throw new IllegalArgumentException("invalid plan case");
        return tx.execute(status->{ authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); var plan=planUnchecked(project,id,true); if(!plan.status().equals("DRAFT") || plan.version()!=expectedVersion) throw new TestManagementConflictException();
            if(jdbc.update("DELETE FROM test_plan_cases WHERE plan_id=? AND case_id=?",id.toString(),caseId.toString())!=1) throw new TestManagementConflictException();
            jdbc.update("UPDATE test_plans SET version=version+1 WHERE id=?",id.toString()); return planUnchecked(project,id,false); });
    }
    public TestPlan dispatchPlanBatch(TrustedRequestContext actor, ProjectRef project, UUID id, UUID requestId, long expectedVersion, java.util.List<SubjectRef> targets, LocalDate dueDate) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES);
        if(id==null || requestId==null || expectedVersion<1 || targets==null || targets.isEmpty() || targets.size()>50 || targets.stream().anyMatch(t->t==null || !t.active()) || new java.util.HashSet<>(targets).size()!=targets.size()) throw new IllegalArgumentException("invalid dispatch batch");
        var payload=new StringBuilder();
        for(var target:targets) for(var value:java.util.List.of(target.issuer(),target.subject())) payload.append(value.length()).append(':').append(value);
        payload.append('|').append(dueDate==null ? "" : dueDate.toString());
        final String hash;
        try { hash=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(payload.toString().getBytes(StandardCharsets.UTF_8))); }
        catch(java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
        try { return tx.execute(status->{
            authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); var plan=planUnchecked(project,id,true);
            var previous=jdbc.query("SELECT plan_id,expected_version,actor_issuer,actor_subject,payload_hash FROM test_plan_batch_dispatches WHERE request_id=? FOR UPDATE",(rs,n)->new Object[]{rs.getString(1),rs.getLong(2),rs.getString(3),rs.getString(4),rs.getString(5)},requestId.toString());
            if(!previous.isEmpty()) { var row=previous.getFirst(); if(!row[0].equals(id.toString()) || !row[1].equals(expectedVersion) || !row[2].equals(actor.subject().issuer()) || !row[3].equals(actor.subject().subject()) || !row[4].equals(hash)) throw new TestManagementConflictException(); return plan; }
            jdbc.update("INSERT INTO test_plan_batch_dispatches VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6))",requestId.toString(),id.toString(),expectedVersion,actor.subject().issuer(),actor.subject().subject(),hash);
            TestPlan result=plan;
            for(int i=0;i<targets.size();i++) { var memberRequest=UUID.nameUUIDFromBytes(("test-plan-batch:"+requestId+":"+i).getBytes(StandardCharsets.UTF_8)); result=dispatchPlan(actor,project,id,memberRequest,expectedVersion+i,targets.get(i),dueDate); }
            return result;
        }); } catch(DuplicateKeyException duplicate) { throw new TestManagementConflictException(); }
    }
    public TestPlan dispatchPlan(TrustedRequestContext actor, ProjectRef project, UUID id, UUID requestId, long expectedVersion, SubjectRef target, LocalDate dueDate) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); if(id==null || requestId==null || expectedVersion<1 || target==null || !target.active()) throw new IllegalArgumentException("invalid dispatch");
        try { return tx.execute(status->{
            authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); var plan=planUnchecked(project,id,true);
            var previous=jdbc.query("SELECT request_id,assignee_issuer,assignee_subject,due_date,actor_issuer,actor_subject,expected_version,plan_id FROM test_plan_dispatches WHERE request_id=? FOR UPDATE",(rs,n)->new Object[]{rs.getString(1),rs.getString(2),rs.getString(3),rs.getObject(4,LocalDate.class),rs.getString(5),rs.getString(6),rs.getLong(7),rs.getString(8)},requestId.toString());
            if(!previous.isEmpty()) { var row=previous.getFirst(); if(!row[7].equals(id.toString()) || !Objects.equals(row[6],expectedVersion) || !row[0].equals(requestId.toString()) || !row[1].equals(target.issuer()) || !row[2].equals(target.subject()) || !Objects.equals(row[3],dueDate) || !row[4].equals(actor.subject().issuer()) || !row[5].equals(actor.subject().subject())) throw new TestManagementConflictException(); return plan; }
            if((!plan.status().equals("DRAFT") && !plan.status().equals("ACTIVE")) || plan.version()!=expectedVersion) throw new TestManagementConflictException();
            if(jdbc.queryForObject("SELECT COUNT(*) FROM test_plan_dispatches WHERE plan_id=? AND BINARY assignee_issuer=BINARY ? AND BINARY assignee_subject=BINARY ?",Integer.class,id.toString(),target.issuer(),target.subject())>0) throw new TestManagementConflictException();
            if(jdbc.queryForObject("SELECT COUNT(*) FROM test_plan_assignment_links l JOIN test_assignments a ON a.id=l.assignment_id WHERE l.plan_id=? AND BINARY a.assignee_issuer=BINARY ? AND BINARY a.assignee_subject=BINARY ? AND a.status IN ('PENDING','COMPLETED')",Integer.class,id.toString(),target.issuer(),target.subject())>0) throw new TestManagementConflictException();
            if(!eligibility.canPerform(target,project,ProjectAction.EXECUTE_TESTS)) throw new IllegalArgumentException("invalid assignee");
            var cases=planCases(actor,project,id); if(cases.isEmpty()) throw new IllegalArgumentException("empty plan");
            for(var item:cases) { var assignmentId=UUID.nameUUIDFromBytes(("test-plan:"+requestId+":"+item.caseId()).getBytes(StandardCharsets.UTF_8));
                jdbc.update("INSERT INTO test_assignments VALUES (?,?,?,?,?,?,?,?,?,NULL,UTC_TIMESTAMP(6))",assignmentId.toString(),item.caseId().toString(),item.caseVersion(),target.issuer(),target.subject(),actor.subject().issuer(),actor.subject().subject(),dueDate,"PENDING");
                jdbc.update("INSERT INTO test_plan_assignment_links VALUES (?,?)",id.toString(),assignmentId.toString()); }
            jdbc.update("INSERT INTO test_plan_dispatches VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",requestId.toString(),id.toString(),expectedVersion,target.issuer(),target.subject(),dueDate,actor.subject().issuer(),actor.subject().subject());
            jdbc.update("UPDATE test_plans SET status='ACTIVE',version=version+1 WHERE id=?",id.toString()); return planUnchecked(project,id,false);
        }); } catch(DuplicateKeyException duplicate) { throw new TestManagementConflictException(); }
    }
    private TestReview reviewUnchecked(ProjectRef project, UUID id, boolean lock) {
        return jdbc.query("SELECT r.case_id,r.case_version,v.title,r.reviewer_issuer,r.reviewer_subject,r.status,r.decision,r.notes,r.created_at,r.completed_at FROM test_case_reviews r JOIN test_case_heads h ON h.id=r.case_id JOIN test_case_versions v ON v.case_id=r.case_id AND v.version=r.case_version WHERE r.id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ?"+(lock ? " FOR UPDATE" : ""),(rs,n)->new TestReview(id,UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getString(8),rs.getTimestamp(9).toLocalDateTime(),rs.getTimestamp(10)==null ? null : rs.getTimestamp(10).toLocalDateTime()),id.toString(),project.tenantId().value(),project.localId()).stream().findFirst().orElseThrow(TestManagementConflictException::new);
    }
    public TestReview requestReview(TrustedRequestContext actor, ProjectRef project, UUID caseId, UUID id, long version, SubjectRef reviewer) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES);
        if(id==null || caseId==null || version<1 || reviewer==null || !reviewer.active() || !eligibility.canView(reviewer,project)) throw new IllegalArgumentException("invalid reviewer");
        getUnchecked(project,caseId,version);
        try { return tx.execute(status->{ authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); if(!eligibility.canView(reviewer,project)) throw new IllegalArgumentException("invalid reviewer");
            jdbc.update("INSERT INTO test_case_reviews VALUES (?,?,?,?,?,?,?,'PENDING',NULL,NULL,NULL,UTC_TIMESTAMP(6),NULL)",id.toString(),caseId.toString(),version,reviewer.issuer(),reviewer.subject(),actor.subject().issuer(),actor.subject().subject());return reviewUnchecked(project,id,false);
        }); } catch(DuplicateKeyException duplicate) {
            authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); if(!eligibility.canView(reviewer,project)) throw new IllegalArgumentException("invalid reviewer");
            var owner=jdbc.query("SELECT requester_issuer,requester_subject FROM test_case_reviews WHERE id=?",(rs,n)->actor.subject().issuer().equals(rs.getString(1)) && actor.subject().subject().equals(rs.getString(2)),id.toString());
            var existing=reviewUnchecked(project,id,false);
            if(owner.size()!=1 || !owner.getFirst() || !existing.caseId().equals(caseId) || existing.caseVersion()!=version || !existing.reviewerIssuer().equals(reviewer.issuer()) || !existing.reviewerSubject().equals(reviewer.subject())) throw new TestManagementConflictException();return existing;
        }
    }
    public TestReviewPage reviewHistory(TrustedRequestContext actor, ProjectRef project, UUID caseId, UUID after, int limit) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES);if(limit<1 || limit>100)throw new IllegalArgumentException("invalid page size");
        var rows=jdbc.query("SELECT r.id,r.case_version,v.title,r.reviewer_issuer,r.reviewer_subject,r.status,r.decision,r.notes,r.created_at,r.completed_at FROM test_case_reviews r JOIN test_case_heads h ON h.id=r.case_id JOIN test_case_versions v ON v.case_id=r.case_id AND v.version=r.case_version WHERE r.case_id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND (? IS NULL OR r.id>?) ORDER BY r.id LIMIT ?",(rs,n)->new TestReview(UUID.fromString(rs.getString(1)),caseId,rs.getLong(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getString(8),rs.getTimestamp(9).toLocalDateTime(),rs.getTimestamp(10)==null ? null : rs.getTimestamp(10).toLocalDateTime()),caseId.toString(),project.tenantId().value(),project.localId(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
        boolean more=rows.size()>limit;var selected=more ? rows.subList(0,limit) : rows;return new TestReviewPage(selected,more ? selected.getLast().id() : null);
    }
    @Override public TestReviewPage myReviews(TrustedRequestContext actor, ProjectRef project, UUID after, int limit) {
        authorize(actor,project,ProjectAction.VIEW);if(limit<1 || limit>100)throw new IllegalArgumentException("invalid page size");
        var rows=jdbc.query("SELECT r.id,r.case_id,r.case_version,v.title,r.reviewer_issuer,r.reviewer_subject,r.status,r.decision,r.notes,r.created_at,r.completed_at FROM test_case_reviews r JOIN test_case_heads h ON h.id=r.case_id JOIN test_case_versions v ON v.case_id=r.case_id AND v.version=r.case_version WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND BINARY r.reviewer_issuer=BINARY ? AND BINARY r.reviewer_subject=BINARY ? AND r.status='PENDING' AND (? IS NULL OR r.id>?) ORDER BY r.id LIMIT ?",(rs,n)->new TestReview(UUID.fromString(rs.getString(1)),UUID.fromString(rs.getString(2)),rs.getLong(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getString(8),rs.getString(9),rs.getTimestamp(10).toLocalDateTime(),rs.getTimestamp(11)==null ? null : rs.getTimestamp(11).toLocalDateTime()),project.tenantId().value(),project.localId(),actor.subject().issuer(),actor.subject().subject(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
        boolean more=rows.size()>limit;var selected=more ? rows.subList(0,limit) : rows;return new TestReviewPage(selected,more ? selected.getLast().id() : null);
    }
    public TestReview myReview(TrustedRequestContext actor, ProjectRef project, UUID id) { authorize(actor,project,ProjectAction.VIEW);var review=reviewUnchecked(project,id,false);if(!review.reviewerIssuer().equals(actor.subject().issuer()) || !review.reviewerSubject().equals(actor.subject().subject()) || !review.status().equals("PENDING"))throw new ProjectAccessDeniedException("review unavailable");return review; }
    public List<TestReviewTransition> reviewTransitions(TrustedRequestContext actor, ProjectRef project, UUID caseId, UUID reviewId) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES);
        return jdbc.query("SELECT t.request_id,t.action,t.new_review_id,t.actor_issuer,t.actor_subject,t.reason,t.created_at FROM test_review_transitions t JOIN test_case_reviews r ON r.id=t.review_id JOIN test_case_heads h ON h.id=r.case_id WHERE r.id=? AND r.case_id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? ORDER BY t.created_at,t.request_id",(rs,n)->new TestReviewTransition(UUID.fromString(rs.getString(1)),reviewId,rs.getString(2),rs.getString(3)==null?null:UUID.fromString(rs.getString(3)),rs.getString(4),rs.getString(5),rs.getString(6),rs.getTimestamp(7).toLocalDateTime()),reviewId.toString(),caseId.toString(),project.tenantId().value(),project.localId());
    }
    public TestReview cancelReview(TrustedRequestContext actor, ProjectRef project, UUID id, UUID requestId, String reason) { return transitionReview(actor,project,id,requestId,null,null,reason); }
    public TestReview reassignReview(TrustedRequestContext actor, ProjectRef project, UUID id, UUID requestId, UUID newId, SubjectRef target, String reason) {
        if(newId==null || target==null || !target.active())throw new IllegalArgumentException("invalid reviewer");return transitionReview(actor,project,id,requestId,newId,target,reason);
    }
    private TestReview transitionReview(TrustedRequestContext actor, ProjectRef project, UUID id, UUID requestId, UUID newId, SubjectRef target, String reason) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES);if(id==null || requestId==null || reason==null || reason.isBlank() || reason.length()>1000)throw new IllegalArgumentException("reason required");
        String normalized=reason.trim(),action=newId==null?"CANCEL":"REASSIGN";
        try{return tx.execute(status->{authorize(actor,project,ProjectAction.MANAGE_TEST_CASES);var current=reviewUnchecked(project,id,true);
            var previous=jdbc.query("SELECT review_id,action,new_review_id,actor_issuer,actor_subject,reason FROM test_review_transitions WHERE request_id=? FOR UPDATE",(rs,n)->new String[]{rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6)},requestId.toString());
            if(!previous.isEmpty()){var row=previous.getFirst();if(!row[0].equals(id.toString()) || !row[1].equals(action) || !Objects.equals(row[2],newId==null?null:newId.toString()) || !row[3].equals(actor.subject().issuer()) || !row[4].equals(actor.subject().subject()) || !row[5].equals(normalized))throw new TestManagementConflictException();var existing=reviewUnchecked(project,newId==null?id:newId,false);if(target!=null && (!existing.reviewerIssuer().equals(target.issuer()) || !existing.reviewerSubject().equals(target.subject())))throw new TestManagementConflictException();return existing;}
            if(!current.status().equals("PENDING"))throw new TestManagementConflictException();
            if(target!=null){if((current.reviewerIssuer().equals(target.issuer()) && current.reviewerSubject().equals(target.subject())) || !eligibility.canView(target,project))throw new IllegalArgumentException("invalid reviewer");
                jdbc.update("INSERT INTO test_case_reviews VALUES (?,?,?,?,?,?,?,'PENDING',NULL,NULL,NULL,UTC_TIMESTAMP(6),NULL)",newId.toString(),current.caseId().toString(),current.caseVersion(),target.issuer(),target.subject(),actor.subject().issuer(),actor.subject().subject());}
            jdbc.update("UPDATE test_case_reviews SET status='CANCELLED' WHERE id=?",id.toString());jdbc.update("INSERT INTO test_review_transitions VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",requestId.toString(),id.toString(),action,newId==null?null:newId.toString(),actor.subject().issuer(),actor.subject().subject(),normalized);return reviewUnchecked(project,newId==null?id:newId,false);
        });}catch(DuplicateKeyException duplicate){throw new TestManagementConflictException();}
    }
    public TestReview submitReview(TrustedRequestContext actor, ProjectRef project, UUID id, UUID resultId, String decision, String notes) {
        authorize(actor,project,ProjectAction.VIEW); if(id==null || resultId==null || decision==null || !Set.of("APPROVED","CHANGES_REQUESTED").contains(decision) || notes==null || notes.getBytes(StandardCharsets.UTF_8).length>65535 || (decision.equals("CHANGES_REQUESTED") && notes.isBlank())) throw new IllegalArgumentException("invalid review conclusion");
        try { return tx.execute(status->{ authorize(actor,project,ProjectAction.VIEW); var current=reviewUnchecked(project,id,true);if(!current.reviewerIssuer().equals(actor.subject().issuer()) || !current.reviewerSubject().equals(actor.subject().subject()))throw new ProjectAccessDeniedException("not reviewer");
            if(current.status().equals("COMPLETED")) {var result=jdbc.queryForObject("SELECT result_request_id FROM test_case_reviews WHERE id=?",String.class,id.toString());if(!Objects.equals(result,resultId.toString()) || !Objects.equals(current.decision(),decision) || !Objects.equals(current.notes(),notes))throw new TestManagementConflictException();return current;}
            if(!current.status().equals("PENDING"))throw new TestManagementConflictException();jdbc.update("UPDATE test_case_reviews SET status='COMPLETED',decision=?,notes=?,result_request_id=?,completed_at=UTC_TIMESTAMP(6) WHERE id=?",decision,notes,resultId.toString(),id.toString());return reviewUnchecked(project,id,false);
        }); } catch(DuplicateKeyException duplicate) {throw new TestManagementConflictException();}
    }
    public List<TestPlanClosure> planClosure(TrustedRequestContext actor, ProjectRef project, UUID id) {
        authorize(actor,project,ProjectAction.VIEW); planUnchecked(project,id,false);
        return jdbc.query("SELECT request_id,actor_issuer,actor_subject,created_at FROM test_plan_closures WHERE plan_id=?",(rs,n)->new TestPlanClosure(UUID.fromString(rs.getString(1)),rs.getString(2),rs.getString(3),rs.getTimestamp(4).toLocalDateTime()),id.toString());
    }
    public TestPlan completePlan(TrustedRequestContext actor, ProjectRef project, UUID id, UUID requestId, long expectedVersion) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); if(id==null || requestId==null || expectedVersion<1) throw new IllegalArgumentException("invalid plan closure");
        try { return tx.execute(status->{
            authorize(actor,project,ProjectAction.MANAGE_TEST_CASES); var plan=planUnchecked(project,id,true);
            var previous=jdbc.query("SELECT plan_id,expected_version,actor_issuer,actor_subject FROM test_plan_closures WHERE request_id=? FOR UPDATE",(rs,n)->new Object[]{rs.getString(1),rs.getLong(2),rs.getString(3),rs.getString(4)},requestId.toString());
            if(!previous.isEmpty()) { var row=previous.getFirst(); if(!row[0].equals(id.toString()) || !Objects.equals(row[1],expectedVersion) || !row[2].equals(actor.subject().issuer()) || !row[3].equals(actor.subject().subject())) throw new TestManagementConflictException(); return plan; }
            if(!plan.status().equals("ACTIVE") || plan.version()!=expectedVersion) throw new TestManagementConflictException();
            var pending=jdbc.queryForObject("SELECT COUNT(*) FROM test_plan_assignment_links l JOIN test_assignments a ON a.id=l.assignment_id WHERE l.plan_id=? AND a.status='PENDING'",Integer.class,id.toString());
            if(pending>0) throw new TestManagementConflictException();
            jdbc.update("INSERT INTO test_plan_closures VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",requestId.toString(),id.toString(),expectedVersion,actor.subject().issuer(),actor.subject().subject());
            jdbc.update("UPDATE test_plans SET status='CLOSED',version=version+1 WHERE id=?",id.toString()); return planUnchecked(project,id,false);
        }); } catch(DuplicateKeyException duplicate) { throw new TestManagementConflictException(); }
    }
    public List<TestAssignmentTransition> assignmentTransitions(TrustedRequestContext actor, ProjectRef project, UUID caseId, UUID assignmentId) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES);
        return jdbc.query("SELECT t.request_id,t.action,t.new_assignment_id,t.actor_issuer,t.actor_subject,t.reason,t.created_at FROM test_assignment_transitions t JOIN test_assignments a ON a.id=t.assignment_id JOIN test_case_heads h ON h.id=a.case_id WHERE a.id=? AND a.case_id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? ORDER BY t.created_at,t.request_id",(rs,n) -> new TestAssignmentTransition(UUID.fromString(rs.getString(1)),assignmentId,rs.getString(2),rs.getString(3)==null ? null : UUID.fromString(rs.getString(3)),rs.getString(4),rs.getString(5),rs.getString(6),rs.getTimestamp(7).toLocalDateTime()),assignmentId.toString(),caseId.toString(),project.tenantId().value(),project.localId());
    }
    public TestAssignment cancelAssignment(TrustedRequestContext actor, ProjectRef project, UUID assignmentId, UUID requestId, String reason) {
        return transition(actor,project,assignmentId,requestId,null,null,reason);
    }
    public TestAssignment reassign(TrustedRequestContext actor, ProjectRef project, UUID assignmentId, UUID requestId, UUID newAssignmentId, SubjectRef target, String reason) {
        if (newAssignmentId==null || target==null || !target.active()) throw new IllegalArgumentException("invalid assignee");
        return transition(actor,project,assignmentId,requestId,newAssignmentId,target,reason);
    }
    private TestAssignment transition(TrustedRequestContext actor, ProjectRef project, UUID assignmentId, UUID requestId, UUID newId, SubjectRef target, String reason) {
        authorize(actor,project,ProjectAction.MANAGE_TEST_CASES);
        if (assignmentId==null || requestId==null || reason==null || reason.isBlank() || reason.length()>1000) throw new IllegalArgumentException("reason and request required");
        String normalized=reason.trim(); String action=newId==null ? "CANCEL" : "REASSIGN";
        try { return tx.execute(status -> {
            authorize(actor,project,ProjectAction.MANAGE_TEST_CASES);
            var current=assignment(project,assignmentId,true);
            var previous=jdbc.query("SELECT assignment_id,action,new_assignment_id,actor_issuer,actor_subject,reason FROM test_assignment_transitions WHERE request_id=? FOR UPDATE", (rs,n) -> new String[]{rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6)}, requestId.toString());
            if (!previous.isEmpty()) {
                var row=previous.getFirst();
                if (!row[0].equals(assignmentId.toString()) || !row[1].equals(action) || !Objects.equals(row[2],newId==null ? null : newId.toString()) || !row[3].equals(actor.subject().issuer()) || !row[4].equals(actor.subject().subject()) || !row[5].equals(normalized)) throw new TestManagementConflictException();
                var existing=assignment(project,newId==null ? assignmentId : newId,false);
                if (target!=null && (!existing.assigneeIssuer().equals(target.issuer()) || !existing.assigneeSubject().equals(target.subject()))) throw new TestManagementConflictException();
                return existing;
            }
            if (!current.status().equals("PENDING")) throw new TestManagementConflictException();
            if (target!=null) {
                if ((current.assigneeIssuer().equals(target.issuer()) && current.assigneeSubject().equals(target.subject())) || !eligibility.canPerform(target,project,ProjectAction.EXECUTE_TESTS)) throw new IllegalArgumentException("invalid assignee");
                var linkedPlans=jdbc.query("SELECT p.id FROM test_plan_assignment_links l JOIN test_plans p ON p.id=l.plan_id WHERE l.assignment_id=? FOR UPDATE",(rs,n)->rs.getString(1),assignmentId.toString());
                for (var linkedPlan:linkedPlans) {
                    var duplicates=jdbc.queryForObject("SELECT COUNT(*) FROM test_plan_assignment_links l JOIN test_assignments a ON a.id=l.assignment_id WHERE l.plan_id=? AND a.case_id=? AND BINARY a.assignee_issuer=BINARY ? AND BINARY a.assignee_subject=BINARY ? AND a.status IN ('PENDING','COMPLETED')",Integer.class,linkedPlan,current.caseId().toString(),target.issuer(),target.subject());
                    if (duplicates>0) throw new TestManagementConflictException();
                }
                jdbc.update("INSERT INTO test_assignments VALUES (?,?,?,?,?,?,?,?,?,NULL,UTC_TIMESTAMP(6))",newId.toString(),current.caseId().toString(),current.caseVersion(),target.issuer(),target.subject(),actor.subject().issuer(),actor.subject().subject(),current.dueDate(),"PENDING");
                jdbc.update("INSERT INTO test_plan_assignment_links (plan_id,assignment_id) SELECT plan_id,? FROM test_plan_assignment_links WHERE assignment_id=?",newId.toString(),assignmentId.toString());
            }
            jdbc.update("UPDATE test_assignments SET status='CANCELLED' WHERE id=?",assignmentId.toString());
            jdbc.update("INSERT INTO test_assignment_transitions VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",requestId.toString(),assignmentId.toString(),action,newId==null ? null : newId.toString(),actor.subject().issuer(),actor.subject().subject(),normalized);
            return assignment(project,newId==null ? assignmentId : newId,false);
        }); } catch (DuplicateKeyException duplicate) { throw new TestManagementConflictException(); }
    }
    public TestAssignment executeAssignment(TrustedRequestContext actor, ProjectRef project, UUID assignmentId, UUID executionId, String result, String notes) {
        authorize(actor, project, ProjectAction.EXECUTE_TESTS);
        if (assignmentId == null || executionId == null) throw new IllegalArgumentException("assignment and execution required");
        return tx.execute(status -> {
            var current = assignment(project, assignmentId, true);
            if (!current.assigneeIssuer().equals(actor.subject().issuer()) || !current.assigneeSubject().equals(actor.subject().subject())) throw new ProjectAccessDeniedException("not assigned");
            var existingExecution = jdbc.query("SELECT id FROM test_executions WHERE id=? FOR UPDATE", (rs,n) -> rs.getString(1), executionId.toString());
            if (!existingExecution.isEmpty()) {
                var links = jdbc.query("SELECT assignment_id FROM test_assignment_execution_links WHERE execution_id=? FOR UPDATE", (rs,n) -> rs.getString(1), executionId.toString());
                if (links.size()!=1 || !links.getFirst().equals(assignmentId.toString())) throw new TestManagementConflictException();
            }
            if (!current.status().equals("PENDING") && existingExecution.isEmpty()) throw new TestManagementConflictException();
            execute(actor, project, current.caseId(), executionId, current.caseVersion(), result, notes);
            if (existingExecution.isEmpty()) jdbc.update("INSERT INTO test_assignment_execution_links VALUES (?,?)", executionId.toString(), assignmentId.toString());
            if (current.status().equals("PENDING") && existingExecution.isEmpty()) jdbc.update("UPDATE test_assignments SET status=?,execution_id=? WHERE id=? AND status='PENDING'", result.equals("BLOCKED") ? "PENDING" : "COMPLETED", executionId.toString(), assignmentId.toString());
            return assignment(project, assignmentId, false);
        });
    }
}
