package com.yunect.devflow.requirement.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.util.*;
public final class RequirementCriteriaService {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;private final RequirementReadPort requirements;
 public RequirementCriteriaService(DataSource ds,ProjectAccessPort access,RequirementReadPort requirements){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.requirements=Objects.requireNonNull(requirements);}
 private void authorize(TrustedRequestContext actor,ProjectRef project,boolean edit){access.requireAccess(actor,project,ProjectAction.VIEW);if(edit)access.requireAccess(actor,project,ProjectAction.EDIT_REQUIREMENT);}
 public RequirementCriteria get(TrustedRequestContext actor,ProjectRef project,UUID id,long version){authorize(actor,project,false);requirements.getVersion(actor,project,id,version);var rows=jdbc.query("SELECT criteria FROM requirement_acceptance_criteria WHERE requirement_id=? AND version=?",(r,n)->r.getString(1),id.toString(),version);return new RequirementCriteria(version,rows.isEmpty()?"":rows.getFirst());}
 private Optional<RequirementCriteria> prior(TrustedRequestContext actor,UUID id,long expected,UUID request,String criteria,boolean lock){return jdbc.query("SELECT requirement_id,version,expected_version,criteria,actor_issuer,actor_subject FROM requirement_criteria_events WHERE request_id=?"+(lock?" FOR UPDATE":""),(r,n)->{if(!id.toString().equals(r.getString(1)) || r.getLong(2)!=expected+1 || r.getLong(3)!=expected || !criteria.equals(r.getString(4)) || !actor.subject().issuer().equals(r.getString(5)) || !actor.subject().subject().equals(r.getString(6)))throw new RequirementConflictException();return new RequirementCriteria(r.getLong(2),r.getString(4));},request.toString()).stream().findFirst();}
 public RequirementCriteria change(TrustedRequestContext actor,ProjectRef project,UUID id,long expected,UUID request,String criteria){
  authorize(actor,project,true);if(id==null || expected<1 || expected==Long.MAX_VALUE || request==null || criteria==null || criteria.getBytes(StandardCharsets.UTF_8).length>262144)throw new IllegalArgumentException("invalid criteria");
  try{return tx.execute(status->{authorize(actor,project,true);requirements.getCurrent(actor,project,id);var oldRequest=prior(actor,id,expected,request,criteria,false);if(oldRequest.isPresent())return oldRequest.get();var rows=jdbc.query("SELECT current_version FROM requirement_heads WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? FOR UPDATE",(r,n)->r.getLong(1),id.toString(),project.tenantId().value(),project.localId());if(rows.size()!=1)throw new RequirementConflictException();oldRequest=prior(actor,id,expected,request,criteria,true);if(oldRequest.isPresent())return oldRequest.get();if(rows.getFirst()!=expected)throw new RequirementConflictException();long next=expected+1;jdbc.update("UPDATE requirement_heads SET current_version=? WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",next,id.toString(),project.tenantId().value(),project.localId());jdbc.update("INSERT INTO requirement_versions(requirement_id,version,title,description) SELECT requirement_id,?,title,description FROM requirement_versions WHERE requirement_id=? AND version=?",next,id.toString(),expected);jdbc.update("INSERT INTO requirement_acceptance_criteria(requirement_id,version,criteria) VALUES (?,?,?)",id.toString(),next,criteria);jdbc.update("INSERT INTO requirement_criteria_events(request_id,requirement_id,version,expected_version,criteria,actor_issuer,actor_subject,created_at) VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),id.toString(),next,expected,criteria,actor.subject().issuer(),actor.subject().subject());return new RequirementCriteria(next,criteria);
  });}catch(DuplicateKeyException e){throw new RequirementConflictException();}
 }
}
