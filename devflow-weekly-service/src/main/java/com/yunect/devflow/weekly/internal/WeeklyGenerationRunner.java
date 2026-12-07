package com.yunect.devflow.weekly.internal;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.weekly.api.WeeklySnapshotWindow;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/** Runs only inside the current week's configured generation window. No user identity is impersonated. */
public final class WeeklyGenerationRunner {
 public record Result(int attempted,int succeeded,int failed) {}
 private final JdbcTemplate jdbc;private final JdbcWeeklyPolicy policies;private final JdbcWeeklyReport reports;private final WeeklySnapshotWindow window;private final Clock clock;private final SubjectRef actor;private final TenantId tenant;
 public WeeklyGenerationRunner(DataSource ds,JdbcWeeklyPolicy policies,JdbcWeeklyReport reports,WeeklySnapshotWindow window,Clock clock,SubjectRef actor){this(ds,policies,reports,window,clock,actor,null);}
 public WeeklyGenerationRunner(DataSource ds,JdbcWeeklyPolicy policies,JdbcWeeklyReport reports,WeeklySnapshotWindow window,Clock clock,SubjectRef actor,TenantId tenant){jdbc=new JdbcTemplate(ds);this.policies=Objects.requireNonNull(policies);this.reports=Objects.requireNonNull(reports);this.window=Objects.requireNonNull(window);this.clock=Objects.requireNonNull(clock);this.actor=Objects.requireNonNull(actor);this.tenant=tenant;if(!actor.active())throw new IllegalArgumentException("inactive scheduler");}
 public Result run(){var now=clock.instant();var week=now.atZone(window.zone()).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);if(!window.permits(week,now))return new Result(0,0,0);String cursor=null;int attempted=0,succeeded=0,failed=0;while(true){var page=policies.requiredPage(cursor,100,tenant);if(page.isEmpty())break;for(var item:page){if(!window.permits(week,clock.instant()))return new Result(attempted,succeeded,failed);var project=item.project();var actorContext=new TrustedRequestContext(actor,project.tenantId(),UUID.randomUUID().toString());UUID reportId=null;String outcome="FAILED",reason=null;try{if(reports.getForManager(actorContext,project,week)!=null)continue;reportId=reports.generateScheduled(actorContext,project,week).id();outcome="READY";succeeded++;}catch(com.yunect.devflow.project.api.ProjectAccessDeniedException | com.yunect.devflow.security.api.TenantAccessDeniedException | SecurityException denied){outcome="DENIED";failed++;}catch(IllegalStateException unavailable){outcome="UNAVAILABLE";reason=WeeklyAttemptReason.of(unavailable);failed++;}catch(RuntimeException failure){failed++;}attempted++;jdbc.update("INSERT INTO weekly_generation_attempts (id,tenant_id,project_id,week_start,attempted_at,outcome,report_id,actor_issuer,actor_subject,reason_code) VALUES (?,?,?,?,?,?,?,?,?,?)",UUID.randomUUID().toString(),project.tenantId().value(),project.localId(),week,LocalDateTime.ofInstant(clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS),ZoneOffset.UTC),outcome,reportId==null?null:reportId.toString(),actor.issuer(),actor.subject(),reason);}cursor=page.getLast().scopeKey();if(page.size()<100)break;}return new Result(attempted,succeeded,failed);}
}
