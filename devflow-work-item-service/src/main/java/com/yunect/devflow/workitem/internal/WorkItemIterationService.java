package com.yunect.devflow.workitem.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import javax.sql.DataSource;
import java.util.*;

public final class WorkItemIterationService implements WorkItemIterationPort {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;private final WorkItemQueryService items;private final ProjectIterationService versions;
 public WorkItemIterationService(DataSource ds,ProjectAccessPort access,WorkItemQueryService items,ProjectIterationService versions){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.items=Objects.requireNonNull(items);this.versions=Objects.requireNonNull(versions);}
 private void authorize(TrustedRequestContext actor,ProjectRef project,boolean edit){access.requireAccess(actor,project,ProjectAction.VIEW);if(edit)access.requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);}
 private UUID uuid(String value){return value==null?null:UUID.fromString(value);}
 private Optional<WorkItemIteration> prior(TrustedRequestContext actor,ProjectRef project,WorkItemId item,long expectedItem,long expectedLink,UUID request,UUID target,Long targetRevision,boolean lock){
  return jdbc.query("SELECT item_id,revision,expected_item_revision,target_id,target_revision,actor_issuer,actor_subject,target_name,tenant_id,project_id FROM work_item_iteration_events WHERE request_id=?"+(lock?" FOR UPDATE":""),(rs,n)->{if(!item.value().toString().equals(rs.getString(1)) || rs.getLong(2)!=expectedLink+1 || rs.getLong(3)!=expectedItem || !Objects.equals(uuid(rs.getString(4)),target) || !Objects.equals(rs.getObject(5,Long.class),targetRevision) || !actor.subject().issuer().equals(rs.getString(6)) || !actor.subject().subject().equals(rs.getString(7)) || !project.tenantId().value().equals(rs.getString(9)) || !project.localId().equals(rs.getString(10)))throw new WorkItemConflictException();return new WorkItemIteration(rs.getLong(2),uuid(rs.getString(4)),rs.getObject(5,Long.class),rs.getString(8));},request.toString()).stream().findFirst();
 }
 private WorkItemIteration head(ProjectRef project,WorkItemId item,boolean lock){return jdbc.query("SELECT revision,target_id,target_revision,target_name FROM work_item_iteration_heads WHERE item_id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?"+(lock?" FOR UPDATE":""),(rs,n)->new WorkItemIteration(rs.getLong(1),uuid(rs.getString(2)),rs.getObject(3,Long.class),rs.getString(4)),item.value().toString(),project.tenantId().value(),project.localId()).stream().findFirst().orElse(new WorkItemIteration(0,null,null,null));}
 public WorkItemIteration get(TrustedRequestContext actor,ProjectRef project,WorkItemId item){authorize(actor,project,false);items.get(actor,project,item);return head(project,item,false);}
 public WorkItemIteration change(TrustedRequestContext actor,ProjectRef project,WorkItemId item,long expectedItem,long expectedLink,UUID request,UUID target,Long targetRevision){
  authorize(actor,project,true);if(item==null || expectedItem<1 || expectedLink<0 || expectedLink==Long.MAX_VALUE || request==null || ((target==null)!=(targetRevision==null)) || (targetRevision!=null && targetRevision<1))throw new IllegalArgumentException("invalid iteration change");
  if(target!=null)return versions.withLockedIteration(actor,project,target,()->changeLocked(actor,project,item,expectedItem,expectedLink,request,target,targetRevision));
  return changeLocked(actor,project,item,expectedItem,expectedLink,request,null,null);
 }
 private WorkItemIteration changeLocked(TrustedRequestContext actor,ProjectRef project,WorkItemId item,long expectedItem,long expectedLink,UUID request,UUID target,Long targetRevision){
  try{return tx.execute(status->{authorize(actor,project,true);items.get(actor,project,item);var existing=prior(actor,project,item,expectedItem,expectedLink,request,target,targetRevision,false);if(existing.isPresent())return existing.get();
   var currentRows=jdbc.query("SELECT version FROM work_items WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? FOR UPDATE",(rs,n)->rs.getLong(1),item.value().toString(),project.tenantId().value(),project.localId());if(currentRows.size()!=1 || currentRows.getFirst()!=expectedItem)throw new WorkItemConflictException();String targetName=null;if(target!=null){var selected=versions.get(actor,project,target);if(selected.revision()!=targetRevision || !Set.of("PLANNED","ACTIVE").contains(selected.status()))throw new WorkItemConflictException();targetName=selected.name();}
   jdbc.update("INSERT INTO work_item_iteration_heads (item_id,tenant_id,project_id,revision,target_id,target_revision) VALUES (?,?,?,0,NULL,NULL) ON DUPLICATE KEY UPDATE item_id=item_id",item.value().toString(),project.tenantId().value(),project.localId());var old=head(project,item,true);existing=prior(actor,project,item,expectedItem,expectedLink,request,target,targetRevision,true);if(existing.isPresent())return existing.get();if(old.revision()!=expectedLink)throw new WorkItemConflictException();
   jdbc.update("UPDATE work_item_iteration_heads SET revision=?,target_id=?,target_revision=?,target_name=? WHERE item_id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",expectedLink+1,target==null?null:target.toString(),targetRevision,targetName,item.value().toString(),project.tenantId().value(),project.localId());
   jdbc.update("INSERT INTO work_item_iteration_events (request_id,tenant_id,project_id,item_id,revision,expected_item_revision,old_target_id,old_target_revision,old_target_name,target_id,target_revision,target_name,actor_issuer,actor_subject,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),project.tenantId().value(),project.localId(),item.value().toString(),expectedLink+1,expectedItem,old.targetId()==null?null:old.targetId().toString(),old.targetRevision(),old.targetName(),target==null?null:target.toString(),targetRevision,targetName,actor.subject().issuer(),actor.subject().subject());return new WorkItemIteration(expectedLink+1,target,targetRevision,targetName);
  });}catch(DuplicateKeyException duplicate){throw new WorkItemConflictException();}
 }
 public WorkItemIterationHistoryPage history(TrustedRequestContext actor,ProjectRef project,WorkItemId item,Long before,int limit){
  authorize(actor,project,false);items.get(actor,project,item);if(limit<1 || limit>100 || (before!=null && before<1))throw new IllegalArgumentException("invalid page");var rows=jdbc.query("SELECT request_id,revision,old_target_id,old_target_revision,old_target_name,target_id,target_revision,target_name,actor_issuer,actor_subject,created_at FROM work_item_iteration_events WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND item_id=? AND (? IS NULL OR revision<?) ORDER BY revision DESC LIMIT ?",(rs,n)->new WorkItemIterationEvent(UUID.fromString(rs.getString(1)),rs.getLong(2),uuid(rs.getString(3)),rs.getObject(4,Long.class),rs.getString(5),uuid(rs.getString(6)),rs.getObject(7,Long.class),rs.getString(8),rs.getString(9),rs.getString(10),rs.getTimestamp(11).toLocalDateTime()),project.tenantId().value(),project.localId(),item.value().toString(),before,before,limit+1);boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new WorkItemIterationHistoryPage(selected,more?selected.getLast().revision():null);
 }
 public WorkItemTargetItemsPage references(TrustedRequestContext actor,ProjectRef project,UUID target,UUID after,int limit){
  authorize(actor,project,false);if(target==null || limit<1 || limit>100)throw new IllegalArgumentException("invalid page");versions.get(actor,project,target);
  var rows=jdbc.query("SELECT i.id,i.title,i.item_type,i.status FROM work_item_iteration_heads t JOIN work_items i ON i.tenant_id=t.tenant_id AND i.project_id=t.project_id AND i.id=t.item_id WHERE t.tenant_id=? AND t.project_id=? AND t.target_id=? AND (? IS NULL OR i.id>?) ORDER BY i.id LIMIT ?",(rs,n)->new WorkItemTargetItemsPage.Item(UUID.fromString(rs.getString(1)),rs.getString(2),rs.getString(3),rs.getString(4)),project.tenantId().value(),project.localId(),target.toString(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
  boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new WorkItemTargetItemsPage(selected,more?selected.getLast().id():null);
 }

 public WorkItemIterationSummary summary(TrustedRequestContext actor,ProjectRef project,UUID target){
  authorize(actor,project,false);if(target==null)throw new IllegalArgumentException("invalid iteration");versions.get(actor,project,target);
  var rows=jdbc.query("SELECT i.item_type,i.status,COUNT(*) FROM work_item_iteration_heads t JOIN work_items i ON i.tenant_id=t.tenant_id AND i.project_id=t.project_id AND i.id=t.item_id WHERE t.tenant_id=? AND t.project_id=? AND t.target_id=? GROUP BY i.item_type,i.status ORDER BY i.item_type,i.status",(rs,n)->new WorkItemIterationSummary.Entry(rs.getString(1),rs.getString(2),rs.getLong(3)),project.tenantId().value(),project.localId(),target.toString());
  return new WorkItemIterationSummary(rows);
 }

}
