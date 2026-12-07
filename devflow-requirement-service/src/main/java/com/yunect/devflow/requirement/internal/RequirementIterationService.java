package com.yunect.devflow.requirement.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import javax.sql.DataSource;
import java.util.*;

public final class RequirementIterationService implements RequirementIterationPort {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;private final RequirementReadPort requirements;private final ProjectIterationService versions;
 public RequirementIterationService(DataSource ds,ProjectAccessPort access,RequirementReadPort requirements,ProjectIterationService versions){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.requirements=Objects.requireNonNull(requirements);this.versions=Objects.requireNonNull(versions);}
 private void authorize(TrustedRequestContext actor,ProjectRef project,boolean edit){access.requireAccess(actor,project,ProjectAction.VIEW);if(edit)access.requireAccess(actor,project,ProjectAction.EDIT_REQUIREMENT);}
 private UUID uuid(String value){return value==null?null:UUID.fromString(value);}
 private Optional<RequirementIteration> prior(TrustedRequestContext actor,UUID requirement,long expectedRequirement,long expectedLink,UUID request,UUID target,Long targetRevision,boolean lock){
  return jdbc.query("SELECT requirement_id,revision,expected_requirement_revision,target_id,target_revision,actor_issuer,actor_subject,target_name FROM requirement_iteration_events WHERE request_id=?"+(lock?" FOR UPDATE":""),(rs,n)->{if(!requirement.toString().equals(rs.getString(1)) || rs.getLong(2)!=expectedLink+1 || rs.getLong(3)!=expectedRequirement || !Objects.equals(uuid(rs.getString(4)),target) || !Objects.equals(rs.getObject(5,Long.class),targetRevision) || !actor.subject().issuer().equals(rs.getString(6)) || !actor.subject().subject().equals(rs.getString(7)))throw new RequirementConflictException();return new RequirementIteration(rs.getLong(2),uuid(rs.getString(4)),rs.getObject(5,Long.class),rs.getString(8));},request.toString()).stream().findFirst();
 }
 private RequirementIteration head(ProjectRef project,UUID requirement,boolean lock){return jdbc.query("SELECT revision,target_id,target_revision,target_name FROM requirement_iteration_heads WHERE requirement_id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?"+(lock?" FOR UPDATE":""),(rs,n)->new RequirementIteration(rs.getLong(1),uuid(rs.getString(2)),rs.getObject(3,Long.class),rs.getString(4)),requirement.toString(),project.tenantId().value(),project.localId()).stream().findFirst().orElse(new RequirementIteration(0,null,null,null));}
 public RequirementIteration get(TrustedRequestContext actor,ProjectRef project,UUID requirement){authorize(actor,project,false);requirements.getCurrent(actor,project,requirement);return head(project,requirement,false);}
 public RequirementIteration change(TrustedRequestContext actor,ProjectRef project,UUID requirement,long expectedRequirement,long expectedLink,UUID request,UUID target,Long targetRevision){
  authorize(actor,project,true);if(requirement==null || expectedRequirement<1 || expectedLink<0 || expectedLink==Long.MAX_VALUE || request==null || ((target==null)!=(targetRevision==null)) || (targetRevision!=null && targetRevision<1))throw new IllegalArgumentException("invalid iteration change");
  if(target!=null)return versions.withLockedIteration(actor,project,target,()->changeLocked(actor,project,requirement,expectedRequirement,expectedLink,request,target,targetRevision));
  return changeLocked(actor,project,requirement,expectedRequirement,expectedLink,request,null,null);
 }
 private RequirementIteration changeLocked(TrustedRequestContext actor,ProjectRef project,UUID requirement,long expectedRequirement,long expectedLink,UUID request,UUID target,Long targetRevision){
  try{return tx.execute(status->{authorize(actor,project,true);requirements.getCurrent(actor,project,requirement);
   var existing=prior(actor,requirement,expectedRequirement,expectedLink,request,target,targetRevision,false);if(existing.isPresent())return existing.get();
   var currentRows=jdbc.query("SELECT current_version FROM requirement_heads WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? FOR UPDATE",(rs,n)->rs.getLong(1),requirement.toString(),project.tenantId().value(),project.localId());if(currentRows.size()!=1 || currentRows.getFirst()!=expectedRequirement)throw new RequirementConflictException();String targetName=null;if(target!=null){var selected=versions.get(actor,project,target);if(selected.revision()!=targetRevision || !Set.of("PLANNED","ACTIVE").contains(selected.status()))throw new RequirementConflictException();targetName=selected.name();}
   jdbc.update("INSERT INTO requirement_iteration_heads (requirement_id,tenant_id,project_id,revision,target_id,target_revision) VALUES (?,?,?,0,NULL,NULL) ON DUPLICATE KEY UPDATE requirement_id=requirement_id",requirement.toString(),project.tenantId().value(),project.localId());var old=head(project,requirement,true);existing=prior(actor,requirement,expectedRequirement,expectedLink,request,target,targetRevision,true);if(existing.isPresent())return existing.get();if(old.revision()!=expectedLink)throw new RequirementConflictException();
   jdbc.update("UPDATE requirement_iteration_heads SET revision=?,target_id=?,target_revision=?,target_name=? WHERE requirement_id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",expectedLink+1,target==null?null:target.toString(),targetRevision,targetName,requirement.toString(),project.tenantId().value(),project.localId());
   jdbc.update("INSERT INTO requirement_iteration_events (request_id,requirement_id,revision,expected_requirement_revision,old_target_id,old_target_revision,target_id,target_revision,actor_issuer,actor_subject,created_at,old_target_name,target_name) VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6),?,?)",request.toString(),requirement.toString(),expectedLink+1,expectedRequirement,old.targetId()==null?null:old.targetId().toString(),old.targetRevision(),target==null?null:target.toString(),targetRevision,actor.subject().issuer(),actor.subject().subject(),old.targetName(),targetName);return new RequirementIteration(expectedLink+1,target,targetRevision,targetName);
  });}catch(DuplicateKeyException duplicate){throw new RequirementConflictException();}
 }
 public RequirementIterationHistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID requirement,Long before,int limit){
  authorize(actor,project,false);requirements.getCurrent(actor,project,requirement);if(limit<1 || limit>100 || (before!=null && before<1))throw new IllegalArgumentException("invalid page");var rows=jdbc.query("SELECT request_id,revision,old_target_id,old_target_revision,old_target_name,target_id,target_revision,target_name,actor_issuer,actor_subject,created_at FROM requirement_iteration_events WHERE requirement_id=? AND (? IS NULL OR revision<?) ORDER BY revision DESC LIMIT ?",(rs,n)->new RequirementIterationEvent(UUID.fromString(rs.getString(1)),rs.getLong(2),uuid(rs.getString(3)),rs.getObject(4,Long.class),rs.getString(5),uuid(rs.getString(6)),rs.getObject(7,Long.class),rs.getString(8),rs.getString(9),rs.getString(10),rs.getTimestamp(11).toLocalDateTime()),requirement.toString(),before,before,limit+1);boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new RequirementIterationHistoryPage(selected,more?selected.getLast().revision():null);
 }
 public RequirementTargetItemsPage references(TrustedRequestContext actor,ProjectRef project,UUID target,UUID after,int limit){
  authorize(actor,project,false);if(target==null || limit<1 || limit>100)throw new IllegalArgumentException("invalid page");versions.get(actor,project,target);
  var rows=jdbc.query("SELECT h.id,h.current_version,v.title FROM requirement_iteration_heads t JOIN requirement_heads h ON h.id=t.requirement_id JOIN requirement_versions v ON v.requirement_id=h.id AND v.version=h.current_version WHERE t.target_id=? AND BINARY t.tenant_id=BINARY ? AND BINARY t.project_id=BINARY ? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND (? IS NULL OR h.id>?) ORDER BY h.id LIMIT ?",(rs,n)->new RequirementTargetItemsPage.Item(UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3)),target.toString(),project.tenantId().value(),project.localId(),project.tenantId().value(),project.localId(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
  boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new RequirementTargetItemsPage(selected,more?selected.getLast().id():null);
 }

 public Map<String,Long> statusCounts(TrustedRequestContext actor,ProjectRef project,UUID target){
  authorize(actor,project,false);if(target==null)throw new IllegalArgumentException("iteration required");versions.get(actor,project,target);
  var result=new LinkedHashMap<String,Long>();
  jdbc.query("SELECT CASE WHEN l.requirement_id IS NULL THEN 'PLANNED' WHEN BINARY l.status=BINARY 'ACCEPTED' AND l.accepted_requirement_version IS NULL THEN 'UNKNOWN' WHEN BINARY l.status=BINARY 'ACCEPTED' AND l.accepted_requirement_version<>h.current_version THEN 'STALE' WHEN BINARY l.status IN ('PLANNED','IN_PROGRESS','READY_FOR_ACCEPTANCE','ACCEPTED','REJECTED') THEN l.status ELSE 'UNKNOWN' END AS bucket,COUNT(*) FROM requirement_iteration_heads t JOIN requirement_heads h ON h.id=t.requirement_id AND BINARY h.tenant_id=BINARY t.tenant_id AND BINARY h.project_id=BINARY t.project_id LEFT JOIN requirement_lifecycle_heads l ON l.requirement_id=h.id AND BINARY l.tenant_id=BINARY h.tenant_id AND BINARY l.project_id=BINARY h.project_id WHERE t.target_id=? AND BINARY t.tenant_id=BINARY ? AND BINARY t.project_id=BINARY ? GROUP BY bucket",r->{result.put(r.getString(1),r.getLong(2));},target.toString(),project.tenantId().value(),project.localId());return Collections.unmodifiableMap(result);
 }

}
