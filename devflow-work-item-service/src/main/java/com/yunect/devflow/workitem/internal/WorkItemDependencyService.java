package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import java.time.LocalDateTime;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class WorkItemDependencyService implements WorkItemDependencyReadPort {
 private static final int MAX_TRAVERSED=10000;
 private final JdbcTemplate jdbc; private final TransactionTemplate tx; private final ProjectAccessPort access; private final WorkItemQueryService items;
 public WorkItemDependencyService(DataSource ds,ProjectAccessPort access,WorkItemQueryService items){this.jdbc=new JdbcTemplate(ds);this.tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.items=Objects.requireNonNull(items);}
 private void authorize(TrustedRequestContext actor,ProjectRef project,boolean edit){access.requireAccess(actor,project,ProjectAction.VIEW);if(edit)access.requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);}
 public boolean change(TrustedRequestContext actor,ProjectRef project,WorkItemId item,WorkItemId prerequisite,UUID request,boolean add){
  authorize(actor,project,true);if(item==null||prerequisite==null||request==null||item.equals(prerequisite))throw new IllegalArgumentException("invalid dependency");
  try{return Boolean.TRUE.equals(tx.execute(status->{
   authorize(actor,project,true);jdbc.update("INSERT INTO work_item_dependency_locks VALUES (?,?) ON DUPLICATE KEY UPDATE tenant_id=tenant_id",project.tenantId().value(),project.localId());items.get(actor,project,item);items.get(actor,project,prerequisite);
   var prior=jdbc.query("SELECT tenant_id,project_id,item_id,prerequisite_id,added,actor_issuer,actor_subject FROM work_item_dependency_events WHERE request_id=? FOR UPDATE",(rs,n)->{if(!project.tenantId().value().equals(rs.getString(1))||!project.localId().equals(rs.getString(2))||!item.value().toString().equals(rs.getString(3))||!prerequisite.value().toString().equals(rs.getString(4))||add!=rs.getBoolean(5)||!actor.subject().issuer().equals(rs.getString(6))||!actor.subject().subject().equals(rs.getString(7)))throw new WorkItemConflictException();return rs.getBoolean(5);},request.toString());if(!prior.isEmpty()){authorize(actor,project,true);items.get(actor,project,item);items.get(actor,project,prerequisite);return prior.getFirst();}
   var tenant=project.tenantId().value();var pid=project.localId();var id=item.value().toString();var before=prerequisite.value().toString();
   if(add){var found=jdbc.query("SELECT 1 FROM work_item_dependencies WHERE tenant_id=? AND project_id=? AND item_id=? AND prerequisite_id=? FOR UPDATE",(rs,n)->true,tenant,pid,id,before);if(!found.isEmpty())throw new WorkItemConflictException();checkCycle(tenant,pid,id,before);jdbc.update("INSERT INTO work_item_dependencies VALUES (?,?,?,?)",tenant,pid,id,before);}
   else if(jdbc.update("DELETE FROM work_item_dependencies WHERE tenant_id=? AND project_id=? AND item_id=? AND prerequisite_id=?",tenant,pid,id,before)!=1)throw new WorkItemConflictException();
   jdbc.update("INSERT INTO work_item_dependency_events VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),tenant,pid,id,before,add,actor.subject().issuer(),actor.subject().subject());authorize(actor,project,true);return add;
  }));}catch(DuplicateKeyException e){throw new WorkItemConflictException();}
 }
 private void checkCycle(String tenant,String project,String target,String start){var seen=new HashSet<String>();var queue=new ArrayDeque<String>();queue.add(start);while(!queue.isEmpty()){var id=queue.removeFirst();if(id.equals(target))throw new WorkItemConflictException();if(!seen.add(id))continue;if(seen.size()>MAX_TRAVERSED)throw new WorkItemConflictException();var next=jdbc.query("SELECT prerequisite_id FROM work_item_dependencies WHERE tenant_id=? AND project_id=? AND item_id=? FOR UPDATE",(rs,n)->rs.getString(1),tenant,project,id);queue.addAll(next);}}
 @Override public Map<UUID,Summary> summary(TrustedRequestContext actor,ProjectRef project,List<UUID> ids){
  authorize(actor,project,false);if(ids==null||ids.size()>100||ids.stream().anyMatch(Objects::isNull)||new HashSet<>(ids).size()!=ids.size())throw new IllegalArgumentException("invalid work item batch");if(ids.isEmpty())return Map.of();
  var args=new ArrayList<Object>();args.add(project.tenantId().value());args.add(project.localId());ids.forEach(id->args.add(id.toString()));var marks=String.join(",",Collections.nCopies(ids.size(),"?"));
  var rows=jdbc.query("SELECT a.id,COUNT(d.prerequisite_id),SUM(CASE WHEN d.prerequisite_id IS NOT NULL AND BINARY b.status IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST') THEN 1 ELSE 0 END),SUM(CASE WHEN d.prerequisite_id IS NOT NULL AND (b.id IS NULL OR b.status IS NULL OR BINARY b.status NOT IN ('TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST','DONE')) THEN 1 ELSE 0 END) FROM work_items a LEFT JOIN work_item_dependencies d ON d.tenant_id=a.tenant_id AND d.project_id=a.project_id AND d.item_id=a.id LEFT JOIN work_items b ON b.tenant_id=d.tenant_id AND b.project_id=d.project_id AND b.id=d.prerequisite_id WHERE a.tenant_id=? AND a.project_id=? AND a.id IN ("+marks+") GROUP BY a.id",(rs,n)->Map.entry(UUID.fromString(rs.getString(1)),new Summary(Math.toIntExact(rs.getLong(2)),Math.toIntExact(rs.getLong(3)),Math.toIntExact(rs.getLong(4)))),args.toArray());
  var result=new HashMap<UUID,Summary>();for(var row:rows)result.put(row.getKey(),row.getValue());if(result.size()!=ids.size())throw new WorkItemConflictException();authorize(actor,project,false);return Map.copyOf(result);
 }
 public record Event(UUID requestId,UUID itemId,String itemTitle,UUID prerequisiteId,String prerequisiteTitle,boolean added,String actorSubject,LocalDateTime createdAt){}
 public record HistoryPage(List<Event> items,LocalDateTime nextAt,UUID nextRequest){}
 public HistoryPage history(TrustedRequestContext actor,ProjectRef project,WorkItemId item,LocalDateTime beforeAt,UUID beforeRequest,int limit){
  authorize(actor,project,false);if(item==null||limit<1||limit>100||(beforeAt==null)!=(beforeRequest==null))throw new IllegalArgumentException("invalid history page");items.get(actor,project,item);
  var rows=jdbc.query("SELECT e.request_id,e.item_id,a.title,e.prerequisite_id,b.title,e.added,e.actor_subject,e.created_at FROM work_item_dependency_events e LEFT JOIN work_items a ON a.tenant_id=e.tenant_id AND a.project_id=e.project_id AND a.id=e.item_id LEFT JOIN work_items b ON b.tenant_id=e.tenant_id AND b.project_id=e.project_id AND b.id=e.prerequisite_id WHERE e.tenant_id=? AND e.project_id=? AND (e.item_id=? OR e.prerequisite_id=?) AND (? IS NULL OR e.created_at<? OR (e.created_at=? AND e.request_id<?)) ORDER BY e.created_at DESC,e.request_id DESC LIMIT ?",(rs,n)->new Event(UUID.fromString(rs.getString(1)),UUID.fromString(rs.getString(2)),rs.getString(3),UUID.fromString(rs.getString(4)),rs.getString(5),rs.getBoolean(6),rs.getString(7),rs.getTimestamp(8).toLocalDateTime()),project.tenantId().value(),project.localId(),item.value().toString(),item.value().toString(),beforeAt,beforeAt,beforeAt,beforeRequest==null?null:beforeRequest.toString(),limit+1);
  authorize(actor,project,false);items.get(actor,project,item);boolean more=rows.size()>limit;var selected=more?List.copyOf(rows.subList(0,limit)):List.copyOf(rows);return new HistoryPage(selected,more?selected.getLast().createdAt():null,more?selected.getLast().requestId():null);
 }
 public WorkItemPage list(TrustedRequestContext actor,ProjectRef project,WorkItemId item,boolean prerequisites,UUID after,int limit){
  authorize(actor,project,false);if(item==null||limit<1||limit>100)throw new IllegalArgumentException("invalid page");items.get(actor,project,item);String source=prerequisites?"item_id":"prerequisite_id",target=prerequisites?"prerequisite_id":"item_id";
  var rows=jdbc.query("SELECT w.id,w.title,w.status,w.version,w.assignee_issuer,w.assignee_subject,w.item_type FROM work_item_dependencies d JOIN work_items w ON w.tenant_id=d.tenant_id AND w.project_id=d.project_id AND w.id=d."+target+" WHERE d.tenant_id=? AND d.project_id=? AND d."+source+"=? AND (? IS NULL OR d."+target+">?) ORDER BY d."+target+" LIMIT ?",(rs,n)->new WorkItemView(new WorkItemId(UUID.fromString(rs.getString(1))),project,rs.getString(2),WorkItemStatus.valueOf(rs.getString(3)),rs.getLong(4),rs.getString(5),rs.getString(6),WorkItemType.valueOf(rs.getString(7))),project.tenantId().value(),project.localId(),item.value().toString(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
  authorize(actor,project,false);items.get(actor,project,item);boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new WorkItemPage(selected,more?selected.getLast().id().value():null);
 }
}
