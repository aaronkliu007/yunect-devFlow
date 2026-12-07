package com.yunect.devflow.code.internal;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.Objects;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/** Background recovery uses the same authorization and verification as manual recovery. */
public final class GitLabAutoBackfillRunner {
    private record Candidate(UUID event, UUID repository, ProjectRef project) {}
    public record Run(int attempted, int recovered, int retry) {}
    private final JdbcTemplate jdbc;
    private final GitLabBackfillService recovery;
    private final SubjectRef service;

    public GitLabAutoBackfillRunner(DataSource source, GitLabBackfillService recovery, SubjectRef service) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(source));
        this.recovery = Objects.requireNonNull(recovery);
        this.service = Objects.requireNonNull(service);
        if (!service.active() || !service.issuer().equals(service.issuer().strip()) || !service.subject().equals(service.subject().strip()))
            throw new IllegalArgumentException("invalid service identity");
    }

    public Run run(int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("invalid limit");
        var rows = jdbc.query("SELECT e.id,b.repository_id,b.tenant_id,b.project_id FROM code_gitlab_push_events e JOIN code_gitlab_bindings b ON b.id=e.binding_id JOIN code_project_repositories r ON r.id=b.repository_id AND BINARY r.tenant_id=BINARY b.tenant_id AND BINARY r.project_id=BINARY b.project_id LEFT JOIN code_gitlab_push_recoveries done ON done.event_id=e.id LEFT JOIN code_gitlab_auto_backfill q ON q.event_id=e.id WHERE e.incomplete=TRUE AND e.total_commits<=1000 AND e.before_revision IS NOT NULL AND e.after_revision IS NOT NULL AND e.before_revision NOT REGEXP '^0+$' AND e.after_revision NOT REGEXP '^0+$' AND b.revoked_at IS NULL AND r.archived_at IS NULL AND done.event_id IS NULL AND (q.event_id IS NULL OR (q.state='RETRY' AND (q.retry_after IS NULL OR q.retry_after<=UTC_TIMESTAMP(6))) OR (q.state='PROCESSING' AND q.lease_until<UTC_TIMESTAMP(6))) ORDER BY e.received_at,e.id LIMIT ?",
                (r,n)->new Candidate(UUID.fromString(r.getString(1)),UUID.fromString(r.getString(2)),new ProjectRef(new TenantId(r.getString(3)),r.getString(4))),limit);
        int attempted=0, recovered=0, retry=0;
        for (var row : rows) {
            jdbc.update("INSERT INTO code_gitlab_auto_backfill(event_id,state) VALUES (?,'RETRY') ON DUPLICATE KEY UPDATE event_id=event_id",row.event().toString());
            var lease=UUID.randomUUID().toString();
            int claimed=jdbc.update("UPDATE code_gitlab_auto_backfill SET state='PROCESSING',lease_token=?,lease_until=DATE_ADD(UTC_TIMESTAMP(6),INTERVAL 5 MINUTE),attempts=attempts+1 WHERE event_id=? AND ((state='RETRY' AND (retry_after IS NULL OR retry_after<=UTC_TIMESTAMP(6))) OR (state='PROCESSING' AND lease_until<UTC_TIMESTAMP(6)))",lease,row.event().toString());
            if(claimed!=1)continue;
            attempted++;
            try {
                recovery.recover(new TrustedRequestContext(service,row.project().tenantId(),"gitlab-auto-backfill"),row.project(),row.repository(),row.event());
                jdbc.update("UPDATE code_gitlab_auto_backfill SET state='DONE',processed_at=UTC_TIMESTAMP(6),lease_token=NULL,lease_until=NULL,retry_after=NULL,failure_reason=NULL WHERE event_id=? AND lease_token=?",row.event().toString(),lease);
                recovered++;
            } catch (RuntimeException failure) {
                String reason = failure instanceof ProjectAccessDeniedException || failure instanceof TenantAccessDeniedException || failure instanceof SecurityException ? "ACCESS_DENIED" : failure instanceof CodeReferenceConflictException ? "PUSH_MISMATCH" : "SOURCE_UNAVAILABLE";
                jdbc.update("UPDATE code_gitlab_auto_backfill SET state='RETRY',processed_at=UTC_TIMESTAMP(6),retry_after=DATE_ADD(UTC_TIMESTAMP(6),INTERVAL 10 MINUTE),lease_token=NULL,lease_until=NULL,failure_reason=? WHERE event_id=? AND lease_token=?",reason,row.event().toString(),lease);
                retry++;
            }
        }
        return new Run(attempted,recovered,retry);
    }
}
