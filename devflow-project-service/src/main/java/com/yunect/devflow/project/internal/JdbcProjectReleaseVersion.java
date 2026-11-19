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

public final class JdbcProjectReleaseVersion implements ProjectReleaseVersionReadPort {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;
 public JdbcProjectReleaseVersion(DataSource ds,ProjectAccessPort access){this.jdbc=new JdbcTemplate(ds);this.tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);}
 private void authorize(TrustedRequestContext actor,ProjectRef project,boolean manage){access.requireAccess(actor,project,ProjectAction.VIEW);if(manage)access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);}
 private String hash(String text){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 private String scope(ProjectRef p){return hash(p.tenantId().value().length()+":"+p.tenantId().value()+p.localId());}
 private String cleanName(String value){if(value==null || value.isBlank() || value.strip().length()>255)throw new IllegalArgumentException("invalid project version name");return value.strip();}
 private void validateDate(LocalDate date){if(date!=null && (date.getYear()<1000 || date.getYear()>9999))throw new IllegalArgumentException("invalid planned date");}
 private ProjectReleaseVersion load(ProjectRef project,UUID id,boolean lock){
  return jdbc.query("SELECT name,planned_date,status,revision FROM project_delivery_versions WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?"+(lock?" FOR UPDATE":""),(rs,n)->new ProjectReleaseVersion(id,rs.getString(1),rs.getObject(2,LocalDate.class),rs.getString(3),rs.getLong(4)),id.toString(),project.tenantId().value(),project.localId()).stream().findFirst().orElseThrow(ProjectReleaseVersionConflictException::new);
 }
 private void event(TrustedRequestContext actor,ProjectReleaseVersion value,UUID request,String action){jdbc.update("INSERT INTO project_delivery_version_events VALUES (?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),value.id().toString(),value.revision(),action,value.name(),value.plannedDate(),value.status(),actor.subject().issuer(),actor.subject().subject());}
 public ProjectReleaseVersion create(TrustedRequestContext actor,ProjectRef project,UUID id,String name,LocalDate date){
  authorize(actor,project,true);if(id==null)throw new IllegalArgumentException("id required");String clean=cleanName(name);validateDate(date);
  try{return tx.execute(status->{authorize(actor,project,true);jdbc.update("INSERT INTO project_delivery_versions VALUES (?,?,?,?,?,?,?,'PLANNED',1,?,?)",id.toString(),project.tenantId().value(),project.localId(),scope(project),hash(clean.toLowerCase(Locale.ROOT)),clean,date,actor.subject().issuer(),actor.subject().subject());var value=load(project,id,false);event(actor,value,id,"CREATED");return value;});}
  catch(DuplicateKeyException conflict){authorize(actor,project,true);var owners=jdbc.query("SELECT creator_issuer,creator_subject FROM project_delivery_versions WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",(rs,n)->actor.subject().issuer().equals(rs.getString(1)) && actor.subject().subject().equals(rs.getString(2)),id.toString(),project.tenantId().value(),project.localId());if(owners.size()!=1 || !owners.getFirst())throw new ProjectReleaseVersionConflictException();var initial=jdbc.query("SELECT name,planned_date,status FROM project_delivery_version_events WHERE request_id=? AND version_id=? AND action_type='CREATED'",(rs,n)->new ProjectReleaseVersion(id,rs.getString(1),rs.getObject(2,LocalDate.class),rs.getString(3),1),id.toString(),id.toString());if(initial.size()!=1 || !initial.getFirst().name().equals(clean) || !Objects.equals(initial.getFirst().plannedDate(),date))throw new ProjectReleaseVersionConflictException();return initial.getFirst();}
 }
 @Override public ProjectReleaseVersion get(TrustedRequestContext actor,ProjectRef project,UUID id){authorize(actor,project,false);if(id==null)throw new IllegalArgumentException("id required");return load(project,id,false);}
 public ProjectReleaseVersion revise(TrustedRequestContext actor,ProjectRef project,UUID id,long expected,String name,LocalDate date){
  authorize(actor,project,true);String clean=cleanName(name);validateDate(date);if(id==null || expected<1 || expected==Long.MAX_VALUE)throw new IllegalArgumentException("invalid revision");
  try{return tx.execute(status->{authorize(actor,project,true);var current=load(project,id,true);if(current.revision()!=expected || !current.status().equals("PLANNED"))throw new ProjectReleaseVersionConflictException();jdbc.update("UPDATE project_delivery_versions SET name=?,name_key=?,planned_date=?,revision=? WHERE id=?",clean,hash(clean.toLowerCase(Locale.ROOT)),date,expected+1,id.toString());var value=load(project,id,false);event(actor,value,UUID.randomUUID(),"UPDATED");return value;});}catch(DuplicateKeyException conflict){throw new ProjectReleaseVersionConflictException();}
 }
 public ProjectReleaseVersion transition(TrustedRequestContext actor,ProjectRef project,UUID id,long expected,UUID request,String target){
  authorize(actor,project,true);if(id==null || request==null || expected<1 || expected==Long.MAX_VALUE || target==null || !Set.of("RELEASED","ARCHIVED").contains(target))throw new IllegalArgumentException("invalid transition");
  try{return tx.execute(status->{authorize(actor,project,true);var current=load(project,id,true);var prior=jdbc.query("SELECT version_id,revision,status,actor_issuer,actor_subject,action_type,name,planned_date FROM project_delivery_version_events WHERE request_id=?",(rs,n)->{if(!id.toString().equals(rs.getString(1)) || rs.getLong(2)!=expected+1 || !target.equals(rs.getString(3)) || !actor.subject().issuer().equals(rs.getString(4)) || !actor.subject().subject().equals(rs.getString(5)) || !"TRANSITION".equals(rs.getString(6)))throw new ProjectReleaseVersionConflictException();return new ProjectReleaseVersion(id,rs.getString(7),rs.getObject(8,LocalDate.class),rs.getString(3),rs.getLong(2));},request.toString());if(!prior.isEmpty())return prior.getFirst();if(current.revision()!=expected || current.status().equals("ARCHIVED") || (target.equals("RELEASED") && !current.status().equals("PLANNED")))throw new ProjectReleaseVersionConflictException();jdbc.update("UPDATE project_delivery_versions SET status=?,revision=? WHERE id=?",target,expected+1,id.toString());var value=load(project,id,false);event(actor,value,request,"TRANSITION");return value;});}catch(DuplicateKeyException conflict){throw new ProjectReleaseVersionConflictException();}
 }
 public ProjectReleaseVersionPage list(TrustedRequestContext actor,ProjectRef project,UUID after,int limit){
  authorize(actor,project,false);if(limit<1 || limit>100)throw new IllegalArgumentException("invalid page");var rows=jdbc.query("SELECT id,name,planned_date,status,revision FROM project_delivery_versions WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND (? IS NULL OR id>?) ORDER BY id LIMIT ?",(rs,n)->new ProjectReleaseVersion(UUID.fromString(rs.getString(1)),rs.getString(2),rs.getObject(3,LocalDate.class),rs.getString(4),rs.getLong(5)),project.tenantId().value(),project.localId(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new ProjectReleaseVersionPage(selected,more?selected.getLast().id():null);
 }
 public ProjectReleaseVersionHistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit){
  authorize(actor,project,false);if(id==null || (before!=null && before<1) || limit<1 || limit>100)throw new IllegalArgumentException("invalid page");load(project,id,false);var rows=jdbc.query("SELECT request_id,revision,action_type,name,planned_date,status,actor_issuer,actor_subject,created_at FROM project_delivery_version_events WHERE version_id=? AND (? IS NULL OR revision<?) ORDER BY revision DESC LIMIT ?",(rs,n)->new ProjectReleaseVersionEvent(UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3),rs.getString(4),rs.getObject(5,LocalDate.class),rs.getString(6),rs.getString(7),rs.getString(8),rs.getTimestamp(9).toLocalDateTime()),id.toString(),before,before,limit+1);boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new ProjectReleaseVersionHistoryPage(selected,more?selected.getLast().revision():null);
 }
}
