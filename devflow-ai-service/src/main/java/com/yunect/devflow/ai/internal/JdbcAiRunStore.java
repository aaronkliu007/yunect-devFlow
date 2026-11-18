package com.yunect.devflow.ai.internal;

import com.yunect.devflow.ai.api.*;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.*;
import java.time.Instant;
import java.util.Optional;
import java.util.Objects;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcAiRunStore implements AiRunStore {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    public JdbcAiRunStore(DataSource dataSource) {
        jdbc = new JdbcTemplate(dataSource);
        transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }
    public void insert(AiRun run) {
        transactions.executeWithoutResult(status -> {
            var project = run.request().project();
            jdbc.update("INSERT INTO ai_runs VALUES (?,?,?,?,?,?,?,?,?)", run.id().toString(), project.tenantId().value(), project.localId(), run.request().skillId(), run.requestedBy().issuer(), run.requestedBy().subject(), run.requestedBy().active(), run.createdAt().toString(), run.status().name());
            for (int i = 0; i < run.request().sources().size(); i++) {
                var source = run.request().sources().get(i);
                jdbc.update("INSERT INTO ai_run_sources VALUES (?,?,?,?,?)", run.id().toString(), i, source.type(), source.id(), source.version());
            }
        });
    }
    public Optional<AiRun> find(UUID id) {
        var rows = jdbc.query("SELECT * FROM ai_runs WHERE id = ?", (rs, row) -> {
            var project = new ProjectRef(new TenantId(rs.getString("tenant_id")), rs.getString("project_id"));
            var sources = jdbc.query("SELECT * FROM ai_run_sources WHERE run_id = ? ORDER BY position", (s, n) -> new SourceReference(s.getString("source_type"), s.getString("source_id"), s.getString("source_version")), id.toString());
            return new AiRun(id, new AiRunRequest(project, rs.getString("skill_id"), sources), new SubjectRef(rs.getString("subject_issuer"), rs.getString("subject_id"), rs.getBoolean("subject_active")), Instant.parse(rs.getString("created_at")), AiRunStatus.valueOf(rs.getString("status")));
        }, id.toString());
        return rows.stream().findFirst();
    }
    public boolean start(UUID id) {
        return jdbc.update("UPDATE ai_runs SET status=? WHERE id=? AND status=?", AiRunStatus.RUNNING.name(), id.toString(), AiRunStatus.PENDING.name()) == 1;
    }
    public boolean complete(UUID id, String result) {
        Objects.requireNonNull(result, "result must not be null");
        if (result.isBlank()) throw new IllegalArgumentException("result must not be blank");
        return Boolean.TRUE.equals(transactions.execute(status -> {
            int changed = jdbc.update("UPDATE ai_runs SET status=? WHERE id=? AND status=?", AiRunStatus.SUCCEEDED.name(), id.toString(), AiRunStatus.RUNNING.name());
            if (changed == 0) return false;
            jdbc.update("INSERT INTO ai_run_results (run_id, content) VALUES (?,?)", id.toString(), result);
            return true;
        }));
    }
    public boolean fail(UUID id) {
        return jdbc.update("UPDATE ai_runs SET status=? WHERE id=? AND status=?", AiRunStatus.FAILED.name(), id.toString(), AiRunStatus.RUNNING.name()) == 1;
    }
    public Optional<String> findResult(UUID id) {
        return jdbc.query("SELECT content FROM ai_run_results WHERE run_id=?", (rs, row) -> rs.getString(1), id.toString()).stream().findFirst();
    }
}
