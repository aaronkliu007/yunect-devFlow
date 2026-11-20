package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Confirms one assignment without modifying the work item's lifecycle. */
public final class WorkItemAcknowledgementService implements WorkItemAcknowledgementPort {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;
 public WorkItemAcknowledgementService(DataSource ds,ProjectAccessPort access){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);}
 private record Current(String issuer,String subject,Long assignmentVersion) {}
 private Current assigned(ProjectRef project,WorkItemId item,boolean lock){
  var rows=jdbc.query("SELECT assignee_issuer,assignee_subject FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?"+(lock?" FOR UPDATE":""),(r,n)->new String[]{r.getString(1),r.getString(2)},project.tenantId().value(),project.localId(),item.value().toString());if(rows.isEmpty())throw new IllegalArgumentException("work item not found");var assignee=rows.getFirst();
  if(assignee[0]==null || assignee[1]==null)return new Current(null,null,null);
  var history=jdbc.query("SELECT version,new_issuer,new_subject FROM work_item_assignment_history WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? ORDER BY version DESC LIMIT 1",(r,n)->new Object[]{r.getLong(1),r.getString(2),r.getString(3)},project.tenantId().value(),project.localId(),item.value().toString());
  if(history.isEmpty() || !Objects.equals(assignee[0],history.getFirst()[1]) || !Objects.equals(assignee[1],history.getFirst()[2]))return new Current(assignee[0],assignee[1],null);
  return new Current(assignee[0],assignee[1],(Long)history.getFirst()[0]);
 }
 private WorkItemAcknowledgement state(TrustedRequestContext actor,ProjectRef project,WorkItemId item,Current current){if(current.assignmentVersion()==null)return new WorkItemAcknowledgement(null,null,null,false);var rows=jdbc.query("SELECT acknowledged_at FROM work_item_acknowledgements WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? AND assignment_version=?",(r,n)->r.getTimestamp(1,Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant(),project.tenantId().value(),project.localId(),item.value().toString(),current.assignmentVersion());return new WorkItemAcknowledgement(current.assignmentVersion(),!rows.isEmpty(),rows.isEmpty()?null:rows.getFirst(),rows.isEmpty() && Objects.equals(current.issuer(),actor.subject().issuer()) && Objects.equals(current.subject(),actor.subject().subject()));}
 @Override public WorkItemAcknowledgement current(TrustedRequestContext actor,ProjectRef project,WorkItemId item){Objects.requireNonNull(item);access.requireAccess(actor,project,ProjectAction.VIEW);return tx.execute(status->{var current=assigned(project,item,true);access.requireAccess(actor,project,ProjectAction.VIEW);return state(actor,project,item,current);});}
 @Override public WorkItemAcknowledgement acknowledge(TrustedRequestContext actor,ProjectRef project,WorkItemId item,long expected,UUID requestId){
  Objects.requireNonNull(item);if(expected<1 || requestId==null)throw new IllegalArgumentException("invalid acknowledgement");access.requireAccess(actor,project,ProjectAction.VIEW);
  try{return tx.execute(status->{var current=assigned(project,item,true);access.requireAccess(actor,project,ProjectAction.VIEW);if(!Objects.equals(current.assignmentVersion(),expected))throw new WorkItemConflictException();if(!Objects.equals(current.issuer(),actor.subject().issuer()) || !Objects.equals(current.subject(),actor.subject().subject()))throw new SecurityException("not current assignee");
   var prior=jdbc.query("SELECT tenant_id,project_id,item_id,assignment_version,actor_issuer,actor_subject FROM work_item_acknowledgements WHERE request_id=? FOR UPDATE",(r,n)->new Object[]{r.getString(1),r.getString(2),r.getString(3),r.getLong(4),r.getString(5),r.getString(6)},requestId.toString());if(!prior.isEmpty()){var x=prior.getFirst();if(!project.tenantId().value().equals(x[0])||!project.localId().equals(x[1])||!item.value().toString().equals(x[2])||!Objects.equals(expected,x[3])||!actor.subject().issuer().equals(x[4])||!actor.subject().subject().equals(x[5]))throw new WorkItemConflictException();return state(actor,project,item,current);}
   var result=state(actor,project,item,current);if(Boolean.TRUE.equals(result.acknowledged()))throw new WorkItemConflictException();
   jdbc.update("INSERT INTO work_item_acknowledgements (tenant_id,project_id,item_id,assignment_version,request_id,actor_issuer,actor_subject,acknowledged_at) VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",project.tenantId().value(),project.localId(),item.value().toString(),expected,requestId.toString(),actor.subject().issuer(),actor.subject().subject());return state(actor,project,item,current);
  });}catch(DuplicateKeyException conflict){throw new WorkItemConflictException();}
 }
}
