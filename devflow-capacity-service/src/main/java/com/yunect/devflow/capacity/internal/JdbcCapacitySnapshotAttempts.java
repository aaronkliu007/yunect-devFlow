package com.yunect.devflow.capacity.internal;
import com.yunect.devflow.capacity.api.ProjectCapacitySnapshotAttemptsPort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
public final class JdbcCapacitySnapshotAttempts implements ProjectCapacitySnapshotAttemptsPort {
 private final JdbcTemplate jdbc;private final ProjectAccessPort access;
 public JdbcCapacitySnapshotAttempts(DataSource ds,ProjectAccessPort access){this.jdbc=new JdbcTemplate(ds);this.access=Objects.requireNonNull(access);}
 private void authorize(TrustedRequestContext actor,ProjectRef project){access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.VIEW_PROJECT_TIME);}
 public Page list(TrustedRequestContext actor,ProjectRef project,LocalDate date){authorize(actor,project);if(date==null)throw new IllegalArgumentException("date required");var rows=jdbc.query("SELECT id,attempted_at,outcome,reason_code,snapshot_id,actor_issuer,actor_subject FROM capacity_snapshot_attempts WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND work_date=? ORDER BY attempted_at DESC,id DESC LIMIT 101",(r,n)->new Attempt(UUID.fromString(r.getString(1)),r.getTimestamp(2).toLocalDateTime().toInstant(ZoneOffset.UTC),r.getString(3),r.getString(4),r.getString(5)==null?null:UUID.fromString(r.getString(5)),r.getString(6),r.getString(7)),project.tenantId().value(),project.localId(),date);authorize(actor,project);return new Page(rows.size()>100?rows.subList(0,100):rows,rows.size()>100);}
}
