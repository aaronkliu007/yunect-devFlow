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

/** Configuration is owned by the work-item module; business transition checks remain authoritative. */
public final class WorkItemWorkflowConfiguration implements WorkItemWorkflowPort {
 private final JdbcTemplate jdbc;private final ProjectAccessPort access;private final TransactionTemplate tx;
 public WorkItemWorkflowConfiguration(DataSource source,ProjectAccessPort access){this.jdbc=new JdbcTemplate(Objects.requireNonNull(source));this.access=Objects.requireNonNull(access);this.tx=new TransactionTemplate(new DataSourceTransactionManager(source));}
 private void require(TrustedRequestContext actor,ProjectRef project,boolean manage){access.requireAccess(actor,project,ProjectAction.VIEW);if(manage)access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);}
 static Set<Edge> defaults(WorkItemType type){
  Objects.requireNonNull(type);var edges=new HashSet<Edge>();for(var from:WorkItemStatus.values())for(var to:WorkItemStatus.values())if(from.canMoveTo(to))edges.add(new Edge(from,to));
  if(type==WorkItemType.TASK)edges.removeIf(e->e.from()==WorkItemStatus.READY_FOR_TEST||e.to()==WorkItemStatus.READY_FOR_TEST);
  else{edges.remove(new Edge(WorkItemStatus.IN_PROGRESS,WorkItemStatus.DONE));edges.add(new Edge(WorkItemStatus.READY_FOR_TEST,WorkItemStatus.DONE));}
  return Set.copyOf(edges);
 }
 private static void validate(WorkItemType type,Set<Edge> edges){
  if(edges==null||edges.stream().anyMatch(Objects::isNull)||!defaults(type).containsAll(edges))throw new IllegalArgumentException("invalid workflow edge");
  var required=type==WorkItemType.DEFECT?List.of(WorkItemStatus.TODO,WorkItemStatus.IN_PROGRESS,WorkItemStatus.BLOCKED,WorkItemStatus.READY_FOR_TEST):List.of(WorkItemStatus.TODO,WorkItemStatus.IN_PROGRESS,WorkItemStatus.BLOCKED);
  for(var start:required){var queue=new ArrayDeque<WorkItemStatus>();var visited=EnumSet.noneOf(WorkItemStatus.class);queue.add(start);while(!queue.isEmpty()){var status=queue.removeFirst();if(!visited.add(status))continue;for(var edge:edges)if(edge.from()==status)queue.add(edge.to());}if(!visited.contains(WorkItemStatus.DONE))throw new IllegalArgumentException("workflow has no path to completion");}
 }
 private static String encode(Set<Edge> edges){return edges.stream().map(e->e.from().name()+":"+e.to().name()).sorted().collect(java.util.stream.Collectors.joining(","));}
 private static Set<Edge> decode(String encoded){var result=new HashSet<Edge>();if(encoded==null||encoded.isEmpty())return result;for(var pair:encoded.split(",")){var parts=pair.split(":",-1);if(parts.length!=2)throw new IllegalStateException("invalid stored workflow");result.add(new Edge(WorkItemStatus.valueOf(parts[0]),WorkItemStatus.valueOf(parts[1])));}return result;}
 /** Called within the work-item transaction. Locking reads avoid stale repeatable-read snapshots. */
 static void requireTransition(JdbcTemplate jdbc,ProjectRef project,WorkItemType type,WorkItemStatus from,WorkItemStatus to){
  String tenant=project.tenantId().value(),pid=project.localId();
  jdbc.update("INSERT INTO work_item_workflow_heads VALUES (?,?,?,0) ON DUPLICATE KEY UPDATE revision=revision",tenant,pid,type.name());
  long revision=Objects.requireNonNull(jdbc.queryForObject("SELECT revision FROM work_item_workflow_heads WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_type=? FOR UPDATE",Long.class,tenant,pid,type.name()));
  boolean allowed=revision==0?defaults(type).contains(new Edge(from,to)):!jdbc.query("SELECT source_status FROM work_item_workflow_edges WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_type=? AND source_status=? AND target_status=? FOR UPDATE",(rs,n)->rs.getString(1),tenant,pid,type.name(),from.name(),to.name()).isEmpty();
  if(!allowed)throw new IllegalArgumentException("transition disabled by project workflow");
 }
 private Snapshot read(ProjectRef p,WorkItemType type){var revisions=jdbc.query("SELECT revision FROM work_item_workflow_heads WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_type=?",(rs,n)->rs.getLong(1),p.tenantId().value(),p.localId(),type.name());if(revisions.isEmpty()||revisions.getFirst()==0)return new Snapshot(0,defaults(type));var edges=jdbc.query("SELECT source_status,target_status FROM work_item_workflow_edges WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_type=?",(rs,n)->new Edge(WorkItemStatus.valueOf(rs.getString(1)),WorkItemStatus.valueOf(rs.getString(2))),p.tenantId().value(),p.localId(),type.name());return new Snapshot(revisions.getFirst(),Set.copyOf(edges));}
 @Override public Snapshot get(TrustedRequestContext actor,ProjectRef project,WorkItemType type){Objects.requireNonNull(type);require(actor,project,false);return tx.execute(status->{var result=read(project,type);require(actor,project,false);return result;});}
 @Override public long update(TrustedRequestContext actor,ProjectRef project,WorkItemType type,long expected,UUID request,Set<Edge> edges){
  Objects.requireNonNull(type);Objects.requireNonNull(request);if(expected<0||expected==Long.MAX_VALUE)throw new IllegalArgumentException("invalid revision");validate(type,edges);var current=Set.copyOf(edges);String encoded=encode(current);require(actor,project,true);
  try{return tx.execute(status->{String tenant=project.tenantId().value(),pid=project.localId();jdbc.update("INSERT INTO work_item_workflow_heads VALUES (?,?,?,0) ON DUPLICATE KEY UPDATE revision=revision",tenant,pid,type.name());jdbc.queryForObject("SELECT revision FROM work_item_workflow_heads WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_type=? FOR UPDATE",Long.class,tenant,pid,type.name());require(actor,project,true);
   var prior=jdbc.query("SELECT tenant_id,project_id,item_type,expected_revision,result_revision,current_edges,actor_issuer,actor_subject FROM work_item_workflow_events WHERE request_id=? FOR UPDATE",(rs,n)->{if(!tenant.equals(rs.getString(1))||!pid.equals(rs.getString(2))||!type.name().equals(rs.getString(3))||expected!=rs.getLong(4)||!encoded.equals(rs.getString(6))||!actor.subject().issuer().equals(rs.getString(7))||!actor.subject().subject().equals(rs.getString(8)))throw new WorkItemConflictException();return rs.getLong(5);},request.toString());if(!prior.isEmpty())return prior.getFirst();
   var previous=read(project,type);if(previous.revision()!=expected)throw new WorkItemConflictException();jdbc.update("DELETE FROM work_item_workflow_edges WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_type=?",tenant,pid,type.name());for(var e:current)jdbc.update("INSERT INTO work_item_workflow_edges VALUES (?,?,?,?,?)",tenant,pid,type.name(),e.from().name(),e.to().name());long revision=expected+1;jdbc.update("UPDATE work_item_workflow_heads SET revision=? WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_type=?",revision,tenant,pid,type.name());jdbc.update("INSERT INTO work_item_workflow_events VALUES (?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),tenant,pid,type.name(),expected,revision,encode(previous.edges()),encoded,actor.subject().issuer(),actor.subject().subject());return revision;});}catch(DuplicateKeyException conflict){throw new WorkItemConflictException();}
 }
 @Override public List<Event> history(TrustedRequestContext actor,ProjectRef project,WorkItemType type,int limit){if(limit<1||limit>100)throw new IllegalArgumentException("invalid limit");Objects.requireNonNull(type);require(actor,project,true);var result=jdbc.query("SELECT request_id,result_revision,previous_edges,current_edges,actor_issuer,actor_subject,occurred_at FROM work_item_workflow_events WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_type=? ORDER BY result_revision DESC LIMIT ?",(rs,n)->new Event(UUID.fromString(rs.getString(1)),rs.getLong(2),decode(rs.getString(3)),decode(rs.getString(4)),rs.getString(5),rs.getString(6),rs.getTimestamp(7,Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant()),project.tenantId().value(),project.localId(),type.name(),limit);require(actor,project,true);return List.copyOf(result);}
 @Override public HistoryPage historyPage(TrustedRequestContext actor,ProjectRef project,WorkItemType type,Long before,int limit){
  if(limit<1||limit>100||(before!=null&&before<1))throw new IllegalArgumentException("invalid history cursor");Objects.requireNonNull(type);require(actor,project,true);
  String sql="SELECT request_id,result_revision,previous_edges,current_edges,actor_issuer,actor_subject,occurred_at FROM work_item_workflow_events WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_type=?"+(before==null?"":" AND result_revision < ?")+" ORDER BY result_revision DESC LIMIT ?";
  Object[] args=before==null?new Object[]{project.tenantId().value(),project.localId(),type.name(),limit+1}:new Object[]{project.tenantId().value(),project.localId(),type.name(),before,limit+1};
  var rows=jdbc.query(sql,(rs,n)->new Event(UUID.fromString(rs.getString(1)),rs.getLong(2),decode(rs.getString(3)),decode(rs.getString(4)),rs.getString(5),rs.getString(6),rs.getTimestamp(7,Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant()),args);require(actor,project,true);var items=List.copyOf(rows.subList(0,Math.min(limit,rows.size())));return new HistoryPage(items,rows.size()>limit?items.getLast().revision():null);
 }
}
