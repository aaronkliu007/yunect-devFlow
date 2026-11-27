package com.yunect.devflow.time.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.time.api.TimePeriodLockedException;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Project-scoped closing dates; caller-visible history never crosses a project boundary. */
public final class JdbcTimePeriodLock {
 public record State(LocalDate lockedThrough,long revision){}
 public record Event(UUID requestId,long revision,LocalDate previous,LocalDate current,String reason,String issuer,String subject,Instant changedAt){}
 private final JdbcTemplate jdbc;private final ProjectAccessPort access;private final TransactionTemplate tx;
 public JdbcTimePeriodLock(DataSource source,ProjectAccessPort access){jdbc=new JdbcTemplate(Objects.requireNonNull(source));this.access=Objects.requireNonNull(access);tx=new TransactionTemplate(new DataSourceTransactionManager(source));}
 private void require(TrustedRequestContext actor,ProjectRef project){access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.VIEW_PROJECT_TIME);access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT_TIME);}
 private State read(ProjectRef p){var rows=jdbc.query("SELECT locked_through,revision FROM time_period_locks WHERE scope_key=?",(rs,n)->new State(rs.getDate(1)==null?null:rs.getDate(1).toLocalDate(),rs.getLong(2)),JdbcTimeActivityDirectory.scope(p));return rows.isEmpty()?new State(null,0):rows.getFirst();}
 public State get(TrustedRequestContext actor,ProjectRef project){require(actor,project);var result=read(project);require(actor,project);return result;}
 public State getForEntry(TrustedRequestContext actor,ProjectRef project){access.requireAccess(actor,project,ProjectAction.VIEW);var result=read(project);access.requireAccess(actor,project,ProjectAction.VIEW);return result;}
 public long update(TrustedRequestContext actor,ProjectRef project,long expected,UUID request,LocalDate date,String reason){
  Objects.requireNonNull(request);if(expected<0||expected==Long.MAX_VALUE||reason==null||reason.isBlank()||reason.strip().length()>500)throw new IllegalArgumentException("valid revision and reason required");String text=reason.strip(),key=JdbcTimeActivityDirectory.scope(project);require(actor,project);
  try{return tx.execute(status->{TimeActivityPolicy.lock(jdbc,project);require(actor,project);var prior=jdbc.query("SELECT scope_key,expected_revision,result_revision,locked_through,reason,actor_issuer,actor_subject FROM time_period_lock_history WHERE request_id=? FOR UPDATE",(rs,n)->{LocalDate saved=rs.getDate(4)==null?null:rs.getDate(4).toLocalDate();if(!key.equals(rs.getString(1))||expected!=rs.getLong(2)||!Objects.equals(date,saved)||!text.equals(rs.getString(5))||!actor.subject().issuer().equals(rs.getString(6))||!actor.subject().subject().equals(rs.getString(7)))throw new TimeEntryConflictException();return rs.getLong(3);},request.toString());if(!prior.isEmpty())return prior.getFirst();var old=read(project);if(old.revision()!=expected)throw new TimeEntryConflictException();long revision=expected+1;jdbc.update("INSERT INTO time_period_locks(scope_key,locked_through,revision) VALUES (?,?,?) ON DUPLICATE KEY UPDATE locked_through=VALUES(locked_through),revision=VALUES(revision)",key,date,revision);jdbc.update("INSERT INTO time_period_lock_history VALUES (?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),key,expected,revision,old.lockedThrough(),date,text,actor.subject().issuer(),actor.subject().subject());return revision;});}catch(DuplicateKeyException e){throw new TimeEntryConflictException();}
 }
 public List<Event> history(TrustedRequestContext actor,ProjectRef project,int limit){if(limit<1||limit>100)throw new IllegalArgumentException("invalid limit");require(actor,project);var rows=jdbc.query("SELECT request_id,result_revision,previous_date,locked_through,reason,actor_issuer,actor_subject,changed_at FROM time_period_lock_history WHERE scope_key=? ORDER BY result_revision DESC LIMIT ?",(rs,n)->new Event(UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getDate(3)==null?null:rs.getDate(3).toLocalDate(),rs.getDate(4)==null?null:rs.getDate(4).toLocalDate(),rs.getString(5),rs.getString(6),rs.getString(7),rs.getTimestamp(8,Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant()),JdbcTimeActivityDirectory.scope(project),limit);require(actor,project);return List.copyOf(rows);}
 static void requireUnlocked(JdbcTemplate jdbc,ProjectRef project,LocalDate date){var rows=jdbc.query("SELECT locked_through FROM time_period_locks WHERE scope_key=? FOR UPDATE",(rs,n)->rs.getDate(1),JdbcTimeActivityDirectory.scope(project));if(!rows.isEmpty()&&rows.getFirst()!=null&&!date.isAfter(rows.getFirst().toLocalDate()))throw new TimePeriodLockedException();}
}
