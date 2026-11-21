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
 @Override public HistoryPage history(TrustedRequestContext actor,ProjectRef project,WorkItemId item,Long before,int limit){
  Objects.requireNonNull(item);if(limit<1 || limit>100 || before!=null && before<1)throw new IllegalArgumentException("invalid history page");access.requireAccess(actor,project,ProjectAction.VIEW);
  return tx.execute(status->{assigned(project,item,true);access.requireAccess(actor,project,ProjectAction.VIEW);var rows=jdbc.query("SELECT assignment_version,actor_issuer,actor_subject,acknowledged_at FROM work_item_acknowledgements WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? AND (? IS NULL OR assignment_version<?) ORDER BY assignment_version DESC LIMIT ?",(r,n)->new HistoryEntry(r.getLong(1),r.getString(2),r.getString(3),r.getTimestamp(4,Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant()),project.tenantId().value(),project.localId(),item.value().toString(),before,before,limit+1);var hasMore=rows.size()>limit;var visible=hasMore?rows.subList(0,limit):rows;return new HistoryPage(visible,hasMore?visible.getLast().assignmentVersion():null);});
 }
 @Override public Map<UUID,WorkItemAcknowledgement> currentForAssignee(TrustedRequestContext actor,ProjectRef project,List<UUID> ids){
  Objects.requireNonNull(ids);if(ids.size()>100 || ids.stream().anyMatch(Objects::isNull))throw new IllegalArgumentException("invalid item ids");
  access.requireAccess(actor,project,ProjectAction.VIEW);
  return tx.execute(status->{
   if(ids.isEmpty()){access.requireAccess(actor,project,ProjectAction.VIEW);return Map.of();}
   var args=new ArrayList<Object>();args.add(project.tenantId().value());args.add(project.localId());args.add(actor.subject().issuer());args.add(actor.subject().subject());ids.forEach(id->args.add(id.toString()));
   var sql="SELECT w.id,h.version,h.new_issuer,h.new_subject,a.acknowledged_at FROM work_items w "
    +"LEFT JOIN work_item_assignment_history h ON BINARY h.tenant_id=BINARY w.tenant_id AND BINARY h.project_id=BINARY w.project_id AND h.item_id=w.id AND h.version=(SELECT MAX(h2.version) FROM work_item_assignment_history h2 WHERE BINARY h2.tenant_id=BINARY w.tenant_id AND BINARY h2.project_id=BINARY w.project_id AND h2.item_id=w.id) "
    +"LEFT JOIN work_item_acknowledgements a ON BINARY a.tenant_id=BINARY w.tenant_id AND BINARY a.project_id=BINARY w.project_id AND a.item_id=w.id AND a.assignment_version=h.version "
    +"WHERE BINARY w.tenant_id=BINARY ? AND BINARY w.project_id=BINARY ? AND BINARY w.assignee_issuer=BINARY ? AND BINARY w.assignee_subject=BINARY ? AND w.id IN ("+String.join(",",Collections.nCopies(ids.size(),"?"))+")";
   var result=new HashMap<UUID,WorkItemAcknowledgement>();jdbc.query(sql,r->{
    var id=UUID.fromString(r.getString(1));var version=r.getObject(2,Long.class);
    if(version==null || !Objects.equals(actor.subject().issuer(),r.getString(3)) || !Objects.equals(actor.subject().subject(),r.getString(4))){result.put(id,new WorkItemAcknowledgement(null,null,null,false));return;}
    var timestamp=r.getTimestamp(5,Calendar.getInstance(TimeZone.getTimeZone("UTC")));result.put(id,new WorkItemAcknowledgement(version,timestamp!=null,timestamp==null?null:timestamp.toInstant(),timestamp==null));
   },args.toArray());access.requireAccess(actor,project,ProjectAction.VIEW);return Map.copyOf(result);
  });
 }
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
