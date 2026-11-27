package com.yunect.devflow.capacity.internal;
import com.yunect.devflow.capacity.api.*;
import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Automatic capture uses a real configured service identity and never backfills old dates. */
public final class CapacitySnapshotRunner {
 public record Result(int attempted,int succeeded,int failed){}
 private final JdbcCapacitySnapshotPolicy policies;private final ProjectCapacitySnapshotPort snapshots;private final DailyCaptureWindow window;private final Clock clock;private final SubjectRef actor;private final JdbcTemplate jdbc;private final TransactionTemplate tx;
 public CapacitySnapshotRunner(DataSource ds,JdbcCapacitySnapshotPolicy policies,ProjectCapacitySnapshotPort snapshots,DailyCaptureWindow window,Clock clock,SubjectRef actor){this.jdbc=new JdbcTemplate(ds);this.tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.policies=Objects.requireNonNull(policies);this.snapshots=Objects.requireNonNull(snapshots);this.window=Objects.requireNonNull(window);this.clock=Objects.requireNonNull(clock);this.actor=Objects.requireNonNull(actor);if(!actor.active()||!actor.issuer().equals(actor.issuer().strip())||!actor.subject().equals(actor.subject().strip()))throw new IllegalArgumentException("invalid scheduler identity");}
 public Result run(){var now=clock.instant();var local=now.atZone(window.zone()).toLocalDate();LocalDate date=null;for(var candidate:List.of(local.minusDays(1),local.minusDays(2)))if(window.permits(candidate,now)){date=candidate;break;}if(date==null)return new Result(0,0,0);final var target=date;String cursor=null;int attempted=0,succeeded=0,failed=0;
  while(true){var page=policies.enabledPage(cursor,100);if(page.isEmpty())break;for(var item:page){if(!window.permits(target,clock.instant()))return new Result(attempted,succeeded,failed);var project=item.project();var context=new TrustedRequestContext(actor,project.tenantId(),UUID.randomUUID().toString());String outcome="FAILED",reason=null;UUID snapshotId=null;boolean skipped=false;
   try{if(snapshots.get(context,project,target)!=null){skipped=true;}else{var snapshot=tx.execute(status->{if(!policies.lockedEnabled(project))return null;return snapshots.capture(context,project,target);});if(snapshot==null)skipped=true;else{snapshotId=snapshot.id();outcome="READY";succeeded++;}}}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){outcome="DENIED";failed++;}catch(IllegalStateException unavailable){outcome="UNAVAILABLE";reason=switch(Objects.toString(unavailable.getMessage(),"")){case "incomplete project plans"->"INCOMPLETE_PLANS";case "outside capture window"->"OUTSIDE_WINDOW";default->"SOURCE_UNAVAILABLE";};failed++;}catch(RuntimeException failure){failed++;}
   if(!skipped){attempted++;jdbc.update("INSERT INTO capacity_snapshot_attempts(id,tenant_id,project_id,work_date,attempted_at,outcome,reason_code,snapshot_id,actor_issuer,actor_subject) VALUES (?,?,?,?,?,?,?,?,?,?)",UUID.randomUUID().toString(),project.tenantId().value(),project.localId(),target,LocalDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MICROS),ZoneOffset.UTC),outcome,reason,snapshotId==null?null:snapshotId.toString(),actor.issuer(),actor.subject());}}
   cursor=page.getLast().scope();if(page.size()<100)break;
  }return new Result(attempted,succeeded,failed);
 }
}
