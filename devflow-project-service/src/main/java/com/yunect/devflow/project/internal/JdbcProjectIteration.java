package com.yunect.devflow.project.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.*;

public final class JdbcProjectIteration implements ProjectIterationService {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;
 public JdbcProjectIteration(DataSource ds,ProjectAccessPort access){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);}
 private void authorize(TrustedRequestContext actor,ProjectRef project,boolean manage){access.requireAccess(actor,project,ProjectAction.VIEW);if(manage)access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);}
 private static String hash(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 private static String scope(ProjectRef p){return hash(p.tenantId().value().length()+":"+p.tenantId().value()+p.localId());}
 private static String clean(String value){if(value==null || value.isBlank() || value.strip().length()>255)throw new IllegalArgumentException("invalid name");return value.strip();}
 private static void dates(LocalDate start,LocalDate end){if(start==null || end==null || start.getYear()<1000 || end.getYear()>9999 || start.isAfter(end))throw new IllegalArgumentException("invalid dates");}
 private ProjectIteration load(ProjectRef project,UUID id,boolean lock){return jdbc.query("SELECT name,start_date,end_date,status,revision FROM project_iterations WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?"+(lock?" FOR UPDATE":""),(r,n)->new ProjectIteration(id,r.getString(1),r.getObject(2,LocalDate.class),r.getObject(3,LocalDate.class),r.getString(4),r.getLong(5)),id.toString(),project.tenantId().value(),project.localId()).stream().findFirst().orElseThrow(ProjectIterationConflictException::new);}
 @Override public <T> T withLockedIteration(TrustedRequestContext actor,ProjectRef project,UUID id,java.util.function.Supplier<T> operation){authorize(actor,project,false);Objects.requireNonNull(id);Objects.requireNonNull(operation);return tx.execute(status->{load(project,id,true);return operation.get();});}
 private void event(TrustedRequestContext actor,ProjectIteration value,UUID request,String action){jdbc.update("INSERT INTO project_iteration_events VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),value.id().toString(),value.revision(),action,value.name(),value.startDate(),value.endDate(),value.status(),actor.subject().issuer(),actor.subject().subject());}
 @Override public ProjectIteration get(TrustedRequestContext actor,ProjectRef project,UUID id){authorize(actor,project,false);if(id==null)throw new IllegalArgumentException("id required");return load(project,id,false);}
 @Override public Map<UUID,ProjectIteration> batch(TrustedRequestContext actor,ProjectRef project,List<UUID> ids){
  authorize(actor,project,false);if(ids==null || ids.size()>100 || ids.stream().anyMatch(Objects::isNull))throw new IllegalArgumentException("invalid ids");if(ids.isEmpty())return Map.of();
  var args=new org.springframework.jdbc.core.namedparam.MapSqlParameterSource().addValue("tenant",project.tenantId().value()).addValue("project",project.localId()).addValue("ids",ids.stream().map(UUID::toString).toList());var values=new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(jdbc).query("SELECT id,name,start_date,end_date,status,revision FROM project_iterations WHERE BINARY tenant_id=BINARY :tenant AND BINARY project_id=BINARY :project AND id IN (:ids)",args,(r,n)->new ProjectIteration(UUID.fromString(r.getString(1)),r.getString(2),r.getObject(3,LocalDate.class),r.getObject(4,LocalDate.class),r.getString(5),r.getLong(6)));var result=new HashMap<UUID,ProjectIteration>();for(var value:values)result.put(value.id(),value);return Map.copyOf(result);
 }
 private Optional<ProjectIteration> replay(TrustedRequestContext actor,UUID id,long revision,UUID request,String action,String name,LocalDate start,LocalDate end,String target){
  return jdbc.query("SELECT iteration_id,revision,action_type,name,start_date,end_date,status,actor_issuer,actor_subject FROM project_iteration_events WHERE request_id=?",(r,n)->{
   if(!id.toString().equals(r.getString(1)) || revision!=r.getLong(2) || !action.equals(r.getString(3)) || !actor.subject().issuer().equals(r.getString(8)) || !actor.subject().subject().equals(r.getString(9)))throw new ProjectIterationConflictException();
   var value=new ProjectIteration(id,r.getString(4),r.getObject(5,LocalDate.class),r.getObject(6,LocalDate.class),r.getString(7),revision);
   if((name!=null && (!name.equals(value.name()) || !Objects.equals(start,value.startDate()) || !Objects.equals(end,value.endDate()))) || (target!=null && !target.equals(value.status())))throw new ProjectIterationConflictException();return value;
  },request.toString()).stream().findFirst();
 }
 @Override public ProjectIteration create(TrustedRequestContext actor,ProjectRef project,UUID id,String name,LocalDate start,LocalDate end){
  authorize(actor,project,true);if(id==null)throw new IllegalArgumentException("id required");String normalized=clean(name);dates(start,end);
  try{return tx.execute(status->{authorize(actor,project,true);jdbc.update("INSERT INTO project_iterations VALUES (?,?,?,?,?,?,?,?, 'PLANNED',1,?,?)",id.toString(),project.tenantId().value(),project.localId(),scope(project),hash(normalized.toLowerCase(Locale.ROOT)),normalized,start,end,actor.subject().issuer(),actor.subject().subject());var value=load(project,id,false);event(actor,value,id,"CREATED");return value;});}
  catch(DuplicateKeyException conflict){authorize(actor,project,true);load(project,id,false);return replay(actor,id,1,id,"CREATED",normalized,start,end,"PLANNED").orElseThrow(ProjectIterationConflictException::new);}
 }
 @Override public ProjectIteration revise(TrustedRequestContext actor,ProjectRef project,UUID id,long expected,UUID request,String name,LocalDate start,LocalDate end){
  authorize(actor,project,true);String normalized=clean(name);dates(start,end);if(id==null || request==null || expected<1 || expected==Long.MAX_VALUE)throw new IllegalArgumentException("invalid revision");
  try{return tx.execute(status->{authorize(actor,project,true);var current=load(project,id,true);var prior=replay(actor,id,expected+1,request,"UPDATED",normalized,start,end,null);if(prior.isPresent())return prior.get();if(current.revision()!=expected || !Set.of("PLANNED","ACTIVE").contains(current.status()))throw new ProjectIterationConflictException();jdbc.update("UPDATE project_iterations SET name=?,name_key=?,start_date=?,end_date=?,revision=? WHERE id=?",normalized,hash(normalized.toLowerCase(Locale.ROOT)),start,end,expected+1,id.toString());var value=load(project,id,false);event(actor,value,request,"UPDATED");return value;});}catch(DuplicateKeyException e){throw new ProjectIterationConflictException();}
 }
 @Override public ProjectIteration transition(TrustedRequestContext actor,ProjectRef project,UUID id,long expected,UUID request,String target){
  authorize(actor,project,true);if(id==null || request==null || expected<1 || expected==Long.MAX_VALUE || target==null || !Set.of("ACTIVE","COMPLETED","CANCELLED").contains(target))throw new IllegalArgumentException("invalid transition");
  try{return tx.execute(status->{authorize(actor,project,true);var current=load(project,id,true);var prior=replay(actor,id,expected+1,request,"TRANSITION",null,null,null,target);if(prior.isPresent())return prior.get();if(current.revision()!=expected || !(current.status().equals("PLANNED") && Set.of("ACTIVE","CANCELLED").contains(target) || current.status().equals("ACTIVE") && Set.of("COMPLETED","CANCELLED").contains(target)))throw new ProjectIterationConflictException();jdbc.update("UPDATE project_iterations SET status=?,revision=? WHERE id=?",target,expected+1,id.toString());var value=load(project,id,false);event(actor,value,request,"TRANSITION");return value;});}catch(DuplicateKeyException e){throw new ProjectIterationConflictException();}
 }
 @Override public ProjectIterationPage list(TrustedRequestContext actor,ProjectRef project,UUID after,int limit){
  authorize(actor,project,false);if(limit<1 || limit>100)throw new IllegalArgumentException("invalid page");var rows=jdbc.query("SELECT id,name,start_date,end_date,status,revision FROM project_iterations WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND (? IS NULL OR id>?) ORDER BY id LIMIT ?",(r,n)->new ProjectIteration(UUID.fromString(r.getString(1)),r.getString(2),r.getObject(3,LocalDate.class),r.getObject(4,LocalDate.class),r.getString(5),r.getLong(6)),project.tenantId().value(),project.localId(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);var selected=rows.subList(0,Math.min(limit,rows.size()));return new ProjectIterationPage(selected,rows.size()>limit?selected.getLast().id():null);
 }
 @Override public ProjectIterationHistory history(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit){
  authorize(actor,project,false);if(id==null || before!=null && before<1 || limit<1 || limit>100)throw new IllegalArgumentException("invalid page");load(project,id,false);var rows=jdbc.query("SELECT request_id,revision,action_type,name,start_date,end_date,status,actor_subject,created_at FROM project_iteration_events WHERE iteration_id=? AND (? IS NULL OR revision<?) ORDER BY revision DESC LIMIT ?",(r,n)->new ProjectIterationHistory.Event(UUID.fromString(r.getString(1)),r.getLong(2),r.getString(3),r.getString(4),r.getObject(5,LocalDate.class),r.getObject(6,LocalDate.class),r.getString(7),r.getString(8),r.getTimestamp(9,Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant()),id.toString(),before,before,limit+1);var selected=rows.subList(0,Math.min(limit,rows.size()));return new ProjectIterationHistory(selected,rows.size()>limit?selected.getLast().revision():null);
 }
}
