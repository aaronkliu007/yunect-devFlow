package com.yunect.devflow.personal.internal;

import com.yunect.devflow.personal.api.DeferredWorkPort;
import com.yunect.devflow.personal.api.DeferredWorkConflictException;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.*;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class DeferredWorkService implements DeferredWorkPort {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final Clock clock;
 public DeferredWorkService(DataSource ds){this(ds,Clock.system(ZoneId.of("Asia/Shanghai")));}
 public DeferredWorkService(DataSource ds,Clock clock){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.clock=Objects.requireNonNull(clock);}
 private static void validate(SubjectRef user,String tenant,String project){if(user==null || !user.active() || user.issuer().length()>255 || user.subject().length()>255 || !user.issuer().equals(user.issuer().strip()) || !user.subject().equals(user.subject().strip()))throw new SecurityException("invalid subject");for(var value:new String[]{tenant,project})if(value==null || value.isBlank() || value.length()>128 || !value.equals(value.strip()))throw new IllegalArgumentException("invalid project key");}
 @Override public Set<UUID> find(SubjectRef user,String tenant,String project,List<UUID> ids){
  return new HashSet<>(activeMarks(user,tenant,project,ids).keySet());
 }
 @Override public Map<UUID,State> states(SubjectRef user,String tenant,String project,List<UUID> ids){var result=new HashMap<UUID,State>();activeMarks(user,tenant,project,ids).forEach((id,date)->result.put(id,new State(date)));return result;}
 private Map<UUID,LocalDate> activeMarks(SubjectRef user,String tenant,String project,List<UUID> ids){
  validate(user,tenant,project);if(ids==null || ids.size()>100 || ids.stream().anyMatch(Objects::isNull))throw new IllegalArgumentException("invalid work items");if(ids.isEmpty())return Map.of();var args=new ArrayList<Object>(List.of(user.issuer(),user.subject(),tenant,project,LocalDate.now(clock)));for(var id:ids)args.add(id.toString());String marks=String.join(",",Collections.nCopies(ids.size(),"?"));var result=new HashMap<UUID,LocalDate>();jdbc.query("SELECT d.item_id,d.resume_on FROM personal_deferred_work d JOIN personal_deferred_owners o ON o.id=d.owner_id WHERE o.issuer=? AND o.subject_id=? AND d.tenant_id=? AND d.project_id=? AND (d.resume_on IS NULL OR d.resume_on>?) AND d.item_id IN ("+marks+")",rs->{var date=rs.getDate(2);result.put(UUID.fromString(rs.getString(1)),date==null?null:date.toLocalDate());},args.toArray());return result;
 }
 @Override public void set(SubjectRef user,String tenant,String project,UUID id,UUID requestId,boolean deferred){
  set(user,tenant,project,id,requestId,deferred,null);
 }
 @Override public void set(SubjectRef user,String tenant,String project,UUID id,UUID requestId,boolean deferred,LocalDate resumeOn){
  if(!deferred && resumeOn!=null)throw new IllegalArgumentException("resume date requires deferred state");
  if(resumeOn!=null && (resumeOn.getYear()<1000 || resumeOn.getYear()>9999))throw new IllegalArgumentException("invalid resume date");
  validate(user,tenant,project);Objects.requireNonNull(id,"work item required");Objects.requireNonNull(requestId,"request required");try{tx.executeWithoutResult(status->{
   jdbc.update("INSERT INTO personal_deferred_owners(issuer,subject_id) VALUES (?,?) ON DUPLICATE KEY UPDATE id=id",user.issuer(),user.subject());Long owner=jdbc.queryForObject("SELECT id FROM personal_deferred_owners WHERE issuer=? AND subject_id=? FOR UPDATE",Long.class,user.issuer(),user.subject());
   var prior=jdbc.query("SELECT owner_id,tenant_id,project_id,item_id,deferred,resume_on FROM personal_deferred_events WHERE request_id=? FOR UPDATE",(rs,n)->{var priorDate=rs.getDate(6);if(!Objects.equals(owner,rs.getLong(1)) || !tenant.equals(rs.getString(2)) || !project.equals(rs.getString(3)) || !id.toString().equals(rs.getString(4)) || deferred!=rs.getBoolean(5) || !Objects.equals(resumeOn,priorDate==null?null:priorDate.toLocalDate()))throw new DeferredWorkConflictException();return true;},requestId.toString());if(!prior.isEmpty())return;
   if(resumeOn!=null && !resumeOn.isAfter(LocalDate.now(clock)))throw new IllegalArgumentException("resume date must be in the future");
   if(deferred)jdbc.update("INSERT INTO personal_deferred_work(owner_id,tenant_id,project_id,item_id,created_at,resume_on) VALUES (?,?,?,?,UTC_TIMESTAMP(6),?) ON DUPLICATE KEY UPDATE resume_on=VALUES(resume_on)",owner,tenant,project,id.toString(),resumeOn);else jdbc.update("DELETE FROM personal_deferred_work WHERE owner_id=? AND tenant_id=? AND project_id=? AND item_id=?",owner,tenant,project,id.toString());jdbc.update("INSERT INTO personal_deferred_events(request_id,owner_id,tenant_id,project_id,item_id,deferred,created_at,resume_on) VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6),?)",requestId.toString(),owner,tenant,project,id.toString(),deferred,resumeOn);
  });}catch(org.springframework.dao.DuplicateKeyException duplicate){throw new DeferredWorkConflictException();}
 }
}
