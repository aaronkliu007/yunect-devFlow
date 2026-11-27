package com.yunect.devflow.weekly.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/** Read-only audit history, scoped by current project management permission. */
public final class JdbcWeeklyAttempts {
 public record Cursor(Instant at,String kind,UUID id) {}
 public record Attempt(UUID id,String kind,Instant at,String outcome,UUID resultId,String actorIssuer,String actorSubject,String reasonCode) { public Attempt(UUID id,String kind,Instant at,String outcome,UUID resultId,String actorIssuer,String actorSubject){this(id,kind,at,outcome,resultId,actorIssuer,actorSubject,null);} }
 public record Page(List<Attempt> items,Cursor next){public Page{items=List.copyOf(items);}}
 private final JdbcTemplate jdbc;private final ProjectAccessPort access;
 public JdbcWeeklyAttempts(DataSource ds,ProjectAccessPort access){jdbc=new JdbcTemplate(ds);this.access=Objects.requireNonNull(access);}
 private void authorize(TrustedRequestContext actor,ProjectRef project){access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);}
 public Page page(TrustedRequestContext actor,ProjectRef project,LocalDate week,Cursor before,int limit){
  authorize(actor,project);if(week==null || week.getDayOfWeek()!=DayOfWeek.MONDAY || limit<1 || limit>100)throw new IllegalArgumentException("invalid history query");
  if(before!=null){if(before.at()==null || before.id()==null || !Set.of("CAPTURE","GENERATION").contains(before.kind()))throw new IllegalArgumentException("invalid cursor");String table=before.kind().equals("CAPTURE")?"weekly_capture_attempts":"weekly_generation_attempts";var found=jdbc.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND week_start=? AND attempted_at=?",Integer.class,before.id().toString(),project.tenantId().value(),project.localId(),week,LocalDateTime.ofInstant(before.at(),ZoneOffset.UTC));if(found==null||found!=1)throw new IllegalArgumentException("invalid cursor");}
  String select="SELECT id,attempted_at,outcome,snapshot_id AS result_id,actor_issuer,actor_subject,reason_code,'CAPTURE' AS kind FROM weekly_capture_attempts WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND week_start=? UNION ALL SELECT id,attempted_at,outcome,report_id AS result_id,actor_issuer,actor_subject,reason_code,'GENERATION' AS kind FROM weekly_generation_attempts WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND week_start=?";
  var args=new ArrayList<Object>(List.of(project.tenantId().value(),project.localId(),week,project.tenantId().value(),project.localId(),week));String filter="";if(before!=null){filter=" WHERE (attempted_at,id,kind)<(?,?,?)";args.add(LocalDateTime.ofInstant(before.at(),ZoneOffset.UTC));args.add(before.id().toString());args.add(before.kind());}args.add(limit+1);
  var rows=jdbc.query("SELECT id,kind,attempted_at,outcome,result_id,actor_issuer,actor_subject,reason_code FROM ("+select+") entries"+filter+" ORDER BY attempted_at DESC,id DESC,kind DESC LIMIT ?",(r,n)->new Attempt(UUID.fromString(r.getString(1)),r.getString(2),r.getObject(3,LocalDateTime.class).toInstant(ZoneOffset.UTC),r.getString(4),r.getString(5)==null?null:UUID.fromString(r.getString(5)),r.getString(6),r.getString(7),r.getString(8)),args.toArray());authorize(actor,project);var selected=rows.size()>limit?rows.subList(0,limit):rows;var last=selected.isEmpty()?null:selected.getLast();return new Page(selected,rows.size()>limit?new Cursor(last.at(),last.kind(),last.id()):null);
 }
}
