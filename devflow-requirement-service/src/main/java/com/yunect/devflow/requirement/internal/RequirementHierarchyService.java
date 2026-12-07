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

public final class RequirementHierarchyService implements RequirementHierarchyPort {
 private final JdbcTemplate jdbc; private final TransactionTemplate tx; private final ProjectAccessPort access; private final RequirementReadPort requirements;
 public RequirementHierarchyService(DataSource ds,ProjectAccessPort access,RequirementReadPort requirements){this.jdbc=new JdbcTemplate(ds);this.tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.requirements=Objects.requireNonNull(requirements);}
 private void authorize(TrustedRequestContext actor,ProjectRef project,boolean edit){access.requireAccess(actor,project,ProjectAction.VIEW);if(edit)access.requireAccess(actor,project,ProjectAction.EDIT_REQUIREMENT);}
 private UUID uuid(String value){return value==null?null:UUID.fromString(value);}
 private String title(ProjectRef project,UUID id){if(id==null)return null;var rows=jdbc.query("SELECT v.title FROM requirement_heads h JOIN requirement_versions v ON v.requirement_id=h.id AND v.version=h.current_version WHERE h.id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? FOR UPDATE",(rs,n)->rs.getString(1),id.toString(),project.tenantId().value(),project.localId());if(rows.size()!=1)throw new RequirementConflictException();return rows.getFirst();}
 private RequirementParent head(UUID id,boolean lock){return jdbc.query("SELECT revision,parent_id FROM requirement_tree_heads WHERE requirement_id=?"+(lock ? " FOR UPDATE" : ""),(rs,n)->new RequirementParent(rs.getLong(1),uuid(rs.getString(2))),id.toString()).stream().findFirst().orElse(new RequirementParent(0,null));}
 public RequirementChildPage roots(TrustedRequestContext actor,ProjectRef project,UUID after,int limit){
  authorize(actor,project,false);if(limit<1 || limit>100)throw new IllegalArgumentException("invalid page");
  var rows=jdbc.query("SELECT h.id,h.current_version,v.title FROM requirement_heads h JOIN requirement_versions v ON v.requirement_id=h.id AND v.version=h.current_version LEFT JOIN requirement_tree_heads t ON t.requirement_id=h.id WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND t.parent_id IS NULL AND (? IS NULL OR h.id>?) ORDER BY h.id LIMIT ?",(rs,n)->new RequirementChildPage.Child(UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3)),project.tenantId().value(),project.localId(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
  boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new RequirementChildPage(selected,more?selected.getLast().id():null);
 }
 public RequirementParent get(TrustedRequestContext actor,ProjectRef project,UUID id){authorize(actor,project,false);requirements.getCurrent(actor,project,id);return head(id,false);}
 public RequirementVersion parentDetail(TrustedRequestContext actor,ProjectRef project,UUID id){var parent=get(actor,project,id);return parent.parentId()==null?null:requirements.getCurrent(actor,project,parent.parentId());}
 public RequirementVersion createChild(TrustedRequestContext actor,ProjectRef project,UUID parent,long expectedParent,UUID child,UUID request,String title,String description){
  authorize(actor,project,true);if(parent==null || child==null || request==null || expectedParent<1 || parent.equals(child))throw new IllegalArgumentException("invalid child");var value=new RequirementVersion(child,project,1,title,description);
  try{return tx.execute(status->{
   authorize(actor,project,true);requirements.getCurrent(actor,project,parent);
   jdbc.update("INSERT INTO requirement_tree_locks (tenant_id,project_id) VALUES (?,?) ON DUPLICATE KEY UPDATE tenant_id=tenant_id",project.tenantId().value(),project.localId());
   var prior=jdbc.query("SELECT c.parent_id,c.parent_version,c.child_id,c.actor_issuer,c.actor_subject,v.title,v.description FROM requirement_child_creations c JOIN requirement_versions v ON v.requirement_id=c.child_id AND v.version=1 WHERE c.request_id=? FOR UPDATE",(rs,n)->{if(!parent.toString().equals(rs.getString(1)) || expectedParent!=rs.getLong(2) || !child.toString().equals(rs.getString(3)) || !actor.subject().issuer().equals(rs.getString(4)) || !actor.subject().subject().equals(rs.getString(5)) || !title.equals(rs.getString(6)) || !description.equals(rs.getString(7)))throw new RequirementConflictException();return value;},request.toString());
   if(!prior.isEmpty())return prior.getFirst();
   var rows=jdbc.query("SELECT current_version FROM requirement_heads WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? FOR UPDATE",(rs,n)->rs.getLong(1),parent.toString(),project.tenantId().value(),project.localId());if(rows.size()!=1 || rows.getFirst()!=expectedParent)throw new RequirementConflictException();
   jdbc.update("INSERT INTO requirement_heads (id,tenant_id,project_id,current_version) VALUES (?,?,?,1)",child.toString(),project.tenantId().value(),project.localId());jdbc.update("INSERT INTO requirement_versions VALUES (?,1,?,?)",child.toString(),title,description);
   String parentTitle=title(project,parent);jdbc.update("INSERT INTO requirement_tree_heads VALUES (?,?,1)",child.toString(),parent.toString());jdbc.update("INSERT INTO requirement_tree_events (request_id,requirement_id,revision,expected_requirement_revision,old_parent_id,parent_id,actor_issuer,actor_subject,created_at,old_parent_title,parent_title) VALUES (?,?,1,1,NULL,?,?,?,UTC_TIMESTAMP(6),NULL,?)",request.toString(),child.toString(),parent.toString(),actor.subject().issuer(),actor.subject().subject(),parentTitle);
   jdbc.update("INSERT INTO requirement_child_creations VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),parent.toString(),expectedParent,child.toString(),actor.subject().issuer(),actor.subject().subject());return value;
  });}catch(DuplicateKeyException duplicate){throw new RequirementConflictException();}
 }
 public RequirementParent change(TrustedRequestContext actor,ProjectRef project,UUID id,long expectedRequirement,long expectedLink,UUID request,UUID parent){
  authorize(actor,project,true);if(id==null || expectedRequirement<1 || expectedLink<0 || expectedLink==Long.MAX_VALUE || request==null)throw new IllegalArgumentException("invalid relation");
  try{return tx.execute(status->{
   authorize(actor,project,true);requirements.getCurrent(actor,project,id);
   jdbc.update("INSERT INTO requirement_tree_locks (tenant_id,project_id) VALUES (?,?) ON DUPLICATE KEY UPDATE tenant_id=tenant_id",project.tenantId().value(),project.localId());
   var prior=jdbc.query("SELECT requirement_id,revision,expected_requirement_revision,parent_id,actor_issuer,actor_subject FROM requirement_tree_events WHERE request_id=? FOR UPDATE",(rs,n)->{if(!id.toString().equals(rs.getString(1)) || rs.getLong(2)!=expectedLink+1 || rs.getLong(3)!=expectedRequirement || !Objects.equals(uuid(rs.getString(4)),parent) || !actor.subject().issuer().equals(rs.getString(5)) || !actor.subject().subject().equals(rs.getString(6)))throw new RequirementConflictException();return new RequirementParent(rs.getLong(2),uuid(rs.getString(4)));},request.toString());
   if(!prior.isEmpty())return prior.getFirst();
   var rows=jdbc.query("SELECT current_version FROM requirement_heads WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? FOR UPDATE",(rs,n)->rs.getLong(1),id.toString(),project.tenantId().value(),project.localId());if(rows.size()!=1 || rows.getFirst()!=expectedRequirement)throw new RequirementConflictException();
   var old=head(id,true);if(old.revision()!=expectedLink)throw new RequirementConflictException();
   if(parent!=null){requirements.getCurrent(actor,project,parent);var seen=new HashSet<UUID>();UUID ancestor=parent;while(ancestor!=null){if(ancestor.equals(id) || !seen.add(ancestor))throw new RequirementConflictException();ancestor=head(ancestor,true).parentId();}}
   jdbc.update("INSERT INTO requirement_tree_heads VALUES (?,?,?) ON DUPLICATE KEY UPDATE parent_id=VALUES(parent_id),revision=VALUES(revision)",id.toString(),parent==null?null:parent.toString(),expectedLink+1);
   String oldTitle=title(project,old.parentId()),newTitle=title(project,parent);jdbc.update("INSERT INTO requirement_tree_events (request_id,requirement_id,revision,expected_requirement_revision,old_parent_id,parent_id,actor_issuer,actor_subject,created_at,old_parent_title,parent_title) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6),?,?)",request.toString(),id.toString(),expectedLink+1,expectedRequirement,old.parentId()==null?null:old.parentId().toString(),parent==null?null:parent.toString(),actor.subject().issuer(),actor.subject().subject(),oldTitle,newTitle);
   return new RequirementParent(expectedLink+1,parent);
  });}catch(DuplicateKeyException duplicate){throw new RequirementConflictException();}
 }
 public RequirementChildPage children(TrustedRequestContext actor,ProjectRef project,UUID parent,UUID after,int limit){
  authorize(actor,project,false);requirements.getCurrent(actor,project,parent);if(limit<1 || limit>100)throw new IllegalArgumentException("invalid page");
  var rows=jdbc.query("SELECT h.id,h.current_version,v.title FROM requirement_tree_heads t JOIN requirement_heads h ON h.id=t.requirement_id JOIN requirement_versions v ON v.requirement_id=h.id AND v.version=h.current_version WHERE t.parent_id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND (? IS NULL OR h.id>?) ORDER BY h.id LIMIT ?",(rs,n)->new RequirementChildPage.Child(UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3)),parent.toString(),project.tenantId().value(),project.localId(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
  boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new RequirementChildPage(selected,more?selected.getLast().id():null);
 }
 public RequirementHierarchyHistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit){
  authorize(actor,project,false);requirements.getCurrent(actor,project,id);if(limit<1 || limit>100 || (before!=null && before<1))throw new IllegalArgumentException("invalid page");
  var rows=jdbc.query("SELECT request_id,revision,old_parent_id,old_parent_title,parent_id,parent_title,actor_issuer,actor_subject,created_at FROM requirement_tree_events WHERE requirement_id=? AND (? IS NULL OR revision<?) ORDER BY revision DESC LIMIT ?",(rs,n)->new RequirementHierarchyHistoryPage.Event(UUID.fromString(rs.getString(1)),rs.getLong(2),uuid(rs.getString(3)),rs.getString(4),uuid(rs.getString(5)),rs.getString(6),rs.getString(7),rs.getString(8),rs.getTimestamp(9).toLocalDateTime()),id.toString(),before,before,limit+1);
  boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new RequirementHierarchyHistoryPage(selected,more?selected.getLast().revision():null);
 }
}
