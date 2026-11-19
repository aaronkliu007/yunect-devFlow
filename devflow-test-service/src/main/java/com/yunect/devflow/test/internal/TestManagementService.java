package com.yunect.devflow.test.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.test.api.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class TestManagementService {
    @FunctionalInterface public interface RequirementValidator { void validate(TrustedRequestContext actor, ProjectRef project, UUID id, long version); }
    private final JdbcTemplate jdbc; private final TransactionTemplate tx; private final ProjectAccessPort access; private final RequirementValidator requirements;
    public TestManagementService(DataSource ds, ProjectAccessPort access, RequirementValidator requirements) {
        this.jdbc = new JdbcTemplate(ds); this.tx = new TransactionTemplate(new DataSourceTransactionManager(ds)); this.access = Objects.requireNonNull(access); this.requirements = Objects.requireNonNull(requirements);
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
    public List<TestCaseVersion> list(TrustedRequestContext actor, ProjectRef project) {
        authorize(actor, project, ProjectAction.VIEW);
        return jdbc.query("SELECT h.id,h.current_version,v.title,v.steps,v.expected,v.requirement_id,v.requirement_version FROM test_case_heads h JOIN test_case_versions v ON v.case_id=h.id AND v.version=h.current_version WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? ORDER BY h.id LIMIT 100", (rs,n) -> new TestCaseVersion(UUID.fromString(rs.getString(1)), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6) == null ? null : UUID.fromString(rs.getString(6)), (Long) rs.getObject(7)), project.tenantId().value(), project.localId());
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
    public List<TestExecution> executions(TrustedRequestContext actor, ProjectRef project, UUID id) {
        authorize(actor, project, ProjectAction.VIEW);
        return jdbc.query("SELECT e.id,e.case_version,e.result,e.notes,e.actor_issuer,e.actor_subject,e.executed_at FROM test_executions e JOIN test_case_heads h ON h.id=e.case_id WHERE e.case_id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? ORDER BY e.executed_at DESC,e.id DESC LIMIT 100", (rs,n) -> new TestExecution(UUID.fromString(rs.getString(1)), id, rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toLocalDateTime()), id.toString(), project.tenantId().value(), project.localId());
    }
}
