package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Confirms one assignment without modifying the work item's lifecycle. */
public final class WorkItemAcknowledgementService implements WorkItemAcknowledgementPort {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;private final java.time.Clock clock;
 public WorkItemAcknowledgementService(DataSource ds,ProjectAccessPort access){this(ds,access,java.time.Clock.system(java.time.ZoneId.of("Asia/Shanghai")));}
 public WorkItemAcknowledgementService(DataSource ds,ProjectAccessPort access,java.time.Clock clock){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.clock=Objects.requireNonNull(clock);}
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
   var acceptedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
   var acceptedAtUtc = LocalDateTime.ofInstant(acceptedAt, ZoneOffset.UTC);
   jdbc.update("INSERT INTO work_item_acknowledgements (tenant_id,project_id,item_id,assignment_version,request_id,actor_issuer,actor_subject,acknowledged_at) VALUES (?,?,?,?,?,?,?,?)",
       project.tenantId().value(), project.localId(), item.value().toString(), expected, requestId.toString(),
       actor.subject().issuer(), actor.subject().subject(), acceptedAtUtc);
   fillMissingDueDate(actor, project, item, acceptedAt.atZone(clock.getZone()).toLocalDate(), acceptedAtUtc);
   return state(actor,project,item,current);
  });}catch(DuplicateKeyException conflict){throw new WorkItemConflictException();}
 }
 private void fillMissingDueDate(TrustedRequestContext actor, ProjectRef project, WorkItemId item,
                                 LocalDate acceptedDate, LocalDateTime acceptedAtUtc) {
  var tenant=project.tenantId().value();var projectId=project.localId();var id=item.value().toString();
  var rows=jdbc.query("SELECT title,status,version,item_type FROM work_items WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",(r,n)->new Object[]{r.getString(1),r.getString(2),r.getLong(3),r.getString(4)},tenant,projectId,id);
  if(rows.isEmpty())throw new IllegalStateException("work item disappeared");var row=rows.getFirst();
  if(!"TASK".equals(row[3]) || "DONE".equals(row[1]))return;
  var plans=jdbc.query("SELECT priority,start_date,due_date FROM work_item_plans WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",(r,n)->new Object[]{r.getString(1),r.getObject(2,java.time.LocalDate.class),r.getObject(3,java.time.LocalDate.class)},tenant,projectId,id);
  Object[] plan=plans.isEmpty()?new Object[]{"NORMAL",null,null}:plans.getFirst();if(plan[2]!=null)return;
  var due=nextWeekday(acceptedDate.plusDays(1));var start=(java.time.LocalDate)plan[1];if(start!=null && start.isAfter(due))due=nextWeekday(start);
  long version=Math.addExact((Long)row[2],1);jdbc.update("UPDATE work_items SET version=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",version,tenant,projectId,id);
  if(plans.isEmpty())jdbc.update("INSERT INTO work_item_plans VALUES (?,?,?,?,?,?)",tenant,projectId,id,plan[0],start,due);
  else jdbc.update("UPDATE work_item_plans SET due_date=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=?",due,tenant,projectId,id);
  jdbc.update("INSERT INTO work_item_plan_history VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
      tenant,projectId,id,version,row[0],plan[0],start,null,row[0],plan[0],start,due,actor.subject().issuer(),actor.subject().subject(),acceptedAtUtc);
 }
 private static java.time.LocalDate nextWeekday(java.time.LocalDate date){while(date.getDayOfWeek()==java.time.DayOfWeek.SATURDAY || date.getDayOfWeek()==java.time.DayOfWeek.SUNDAY)date=date.plusDays(1);return date;}
}
