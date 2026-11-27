package com.yunect.devflow.capacity.internal;
import com.yunect.devflow.capacity.api.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.time.api.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcProjectCapacitySnapshot implements ProjectCapacitySnapshotPort {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;private final ProjectCapacityPlanPort plans;private final TimeEntryService time;private final Clock clock;private final DailyCaptureWindow window;
 private record Key(String issuer,String subject){}
 public JdbcProjectCapacitySnapshot(DataSource ds,ProjectAccessPort access,ProjectCapacityPlanPort plans,TimeEntryService time,Clock clock,DailyCaptureWindow window){this.jdbc=new JdbcTemplate(ds);this.tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.plans=Objects.requireNonNull(plans);this.time=Objects.requireNonNull(time);this.clock=Objects.requireNonNull(clock);this.window=Objects.requireNonNull(window);}
 private void authorize(TrustedRequestContext actor,ProjectRef project,boolean write){access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.VIEW_PROJECT_TIME);if(write)access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);}
 private static String scope(ProjectRef project){try{var tenant=project.tenantId().value();var id=project.localId();return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((tenant.length()+":"+tenant+id.length()+":"+id).getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 public Snapshot get(TrustedRequestContext actor,ProjectRef project,LocalDate date){authorize(actor,project,false);if(date==null)throw new IllegalArgumentException("date required");var snapshot=load(project,date);authorize(actor,project,false);return snapshot;}
 private Snapshot load(ProjectRef project,LocalDate date){var headers=jdbc.query("SELECT id,captured_at,zone_id FROM capacity_project_daily_snapshots WHERE scope_key=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND work_date=?",(r,n)->new Object[]{UUID.fromString(r.getString(1)),r.getTimestamp(2).toLocalDateTime().toInstant(ZoneOffset.UTC),r.getString(3)},scope(project),project.tenantId().value(),project.localId(),date);if(headers.isEmpty())return null;var header=headers.getFirst();var rows=jdbc.query("SELECT person_issuer,person_subject,planned_hours,reported_hours FROM capacity_project_daily_snapshot_members WHERE snapshot_id=? ORDER BY person_issuer,person_subject",(r,n)->new Member(r.getString(1),r.getString(2),r.getBigDecimal(3),r.getBigDecimal(4)),header[0].toString());return new Snapshot((UUID)header[0],date,(Instant)header[1],(String)header[2],rows);}
 private static void check(BigDecimal value){if(value==null||value.signum()<0||value.precision()>10||value.scale()>2)throw new IllegalArgumentException("invalid source hours");}
 public Snapshot capture(TrustedRequestContext actor,ProjectRef project,LocalDate date){authorize(actor,project,true);if(date==null)throw new IllegalArgumentException("date required");var existing=load(project,date);if(existing!=null){authorize(actor,project,true);return existing;}if(!window.permits(date,clock.instant()))throw new IllegalStateException("outside capture window");
  try{return tx.execute(status->{authorize(actor,project,true);var planPage=plans.list(actor,project,date);if(planPage.incomplete())throw new IllegalStateException("incomplete project plans");var summary=time.summary(actor,project,new TimeEntryFilter(date,date,null,null,null,null,true));var combined=new LinkedHashMap<Key,Member>();for(var plan:planPage.items()){check(plan.plannedHours());var key=new Key(plan.issuer(),plan.subject());if(combined.putIfAbsent(key,new Member(key.issuer(),key.subject(),plan.plannedHours(),null))!=null)throw new IllegalStateException("duplicate plan");}var seen=new HashSet<Key>();for(var person:summary.people()){check(person.hours());var key=new Key(person.actorIssuer(),person.actorSubject());if(!seen.add(key))throw new IllegalStateException("duplicate person");var prior=combined.get(key);combined.put(key,new Member(key.issuer(),key.subject(),prior==null?null:prior.plannedHours(),person.hours()));}authorize(actor,project,true);var now=clock.instant().truncatedTo(ChronoUnit.MICROS);if(!window.permits(date,now))throw new IllegalStateException("outside capture window");var id=UUID.randomUUID();jdbc.update("INSERT INTO capacity_project_daily_snapshots(id,scope_key,tenant_id,project_id,work_date,captured_at,zone_id) VALUES (?,?,?,?,?,?,?)",id.toString(),scope(project),project.tenantId().value(),project.localId(),date,LocalDateTime.ofInstant(now,ZoneOffset.UTC),window.zone().getId());for(var member:combined.values())jdbc.update("INSERT INTO capacity_project_daily_snapshot_members VALUES (?,?,?,?,?)",id.toString(),member.issuer(),member.subject(),member.plannedHours(),member.reportedHours());return load(project,date);});}catch(DuplicateKeyException conflict){var winner=load(project,date);if(winner==null)throw conflict;authorize(actor,project,true);return winner;}
 }
}
