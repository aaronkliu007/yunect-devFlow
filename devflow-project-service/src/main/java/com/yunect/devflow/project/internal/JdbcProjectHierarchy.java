package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Project-owned hierarchy; relations never grant project access. */
public final class JdbcProjectHierarchy implements ProjectHierarchyPort {
    private final JdbcTemplate jdbc;
    private final ProjectAccessPort access;
    private final TransactionTemplate transactions;
    public JdbcProjectHierarchy(DataSource source, ProjectAccessPort access) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(source));
        this.access = Objects.requireNonNull(access);
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(source));
    }
    private void require(TrustedRequestContext actor, ProjectRef project, ProjectAction action) {
        access.requireAccess(actor, project, ProjectAction.VIEW);
        if (action != ProjectAction.VIEW) access.requireAccess(actor, project, action);
    }
    private void exists(ProjectRef project) {
        var count=jdbc.queryForObject("SELECT COUNT(*) FROM project_catalog WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",Long.class,project.tenantId().value(),project.localId());
        if (count==null || count!=1) throw new IllegalArgumentException("project unavailable");
    }
    private Parent raw(ProjectRef child) {
        return jdbc.query("SELECT parent_id,revision FROM project_hierarchy WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",(rs,n)->new Parent(rs.getString(1)==null?null:new ProjectRef(child.tenantId(),rs.getString(1)),rs.getLong(2)),child.tenantId().value(),child.localId()).stream().findFirst().orElse(new Parent(null,0));
    }
    @Override public Parent parent(TrustedRequestContext actor, ProjectRef child) {
        Objects.requireNonNull(child);require(actor,child,ProjectAction.VIEW);exists(child);var result=raw(child);
        if(result.parent()!=null)try{require(actor,result.parent(),ProjectAction.VIEW);}catch(ProjectAccessDeniedException denied){require(actor,child,ProjectAction.VIEW);return new Parent(null,result.revision());}
        require(actor,child,ProjectAction.VIEW);return result;
    }
    private List<Parent> ancestry(ProjectRef root,ProjectRef candidate){
        var path=new ArrayList<Parent>();var visited=new HashSet<String>();var current=candidate;
        while(!current.equals(root)){
            if(!visited.add(current.localId()) || visited.size()>10000)throw new ProjectHierarchyConflictException();
            var relation=raw(current);path.add(relation);if(relation.parent()==null)break;current=relation.parent();
        }
        return path;
    }
    @Override public boolean within(TrustedRequestContext actor,ProjectRef root,ProjectRef candidate){
        Objects.requireNonNull(root);Objects.requireNonNull(candidate);if(!root.tenantId().equals(candidate.tenantId()))throw new IllegalArgumentException("invalid project scope");
        require(actor,root,ProjectAction.VIEW);require(actor,candidate,ProjectAction.VIEW);exists(root);exists(candidate);
        var path=ancestry(root,candidate);var matched=root.equals(candidate)||(!path.isEmpty()&&root.equals(path.getLast().parent()));
        require(actor,root,ProjectAction.VIEW);require(actor,candidate,ProjectAction.VIEW);if(!path.equals(ancestry(root,candidate)))throw new ProjectHierarchyConflictException();return matched;
    }
    @Override public ChildrenPage children(TrustedRequestContext actor, ProjectRef parent, String after, int limit) {
        Objects.requireNonNull(parent);
        if(limit<1 || limit>100 || after!=null && !after.matches("[a-z0-9][a-z0-9_-]{0,127}"))throw new IllegalArgumentException("invalid child page");
        require(actor,parent,ProjectAction.VIEW);exists(parent);
        if(after!=null){var cursor=new ProjectRef(parent.tenantId(),after);require(actor,cursor,ProjectAction.VIEW);if(!parent.equals(raw(cursor).parent()))throw new IllegalArgumentException("invalid child cursor");}
        var visible=new ArrayList<ProjectSummary>();String scan=after;int scanned=0;boolean exhausted=false;
        while(visible.size()<=limit && scanned<2000){
            var batch=jdbc.query("SELECT p.project_id,p.name FROM project_hierarchy h JOIN project_catalog p ON BINARY p.tenant_id=BINARY h.tenant_id AND BINARY p.project_id=BINARY h.project_id WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.parent_id=BINARY ? AND (? IS NULL OR BINARY p.project_id>BINARY ?) AND (EXISTS (SELECT 1 FROM project_grants g WHERE BINARY g.tenant_id=BINARY p.tenant_id AND BINARY g.project_id=BINARY p.project_id AND BINARY g.issuer=BINARY ? AND BINARY g.subject_id=BINARY ? AND g.action='VIEW') OR EXISTS (SELECT 1 FROM project_invitations i WHERE BINARY i.tenant_id=BINARY p.tenant_id AND BINARY i.project_id=BINARY p.project_id AND BINARY i.target_issuer=BINARY ? AND BINARY i.target_subject=BINARY ? AND i.status='ACCEPTED' AND i.expires_at>UTC_TIMESTAMP(6))) ORDER BY BINARY p.project_id LIMIT 100",
                (rs,n)->new ProjectSummary(new ProjectRef(parent.tenantId(),rs.getString(1)),rs.getString(2)),parent.tenantId().value(),parent.localId(),scan,scan,actor.subject().issuer(),actor.subject().subject(),actor.subject().issuer(),actor.subject().subject());
            if(batch.isEmpty()){exhausted=true;break;}
            for(var candidate:batch){scan=candidate.project().localId();scanned++;try{require(actor,candidate.project(),ProjectAction.VIEW);visible.add(candidate);}catch(ProjectAccessDeniedException denied){/* candidate is no longer accessible */}if(visible.size()>limit || scanned>=2000)break;}
            if(batch.size()<100 && visible.size()<=limit && scanned<2000){exhausted=true;break;}
        }
        require(actor,parent,ProjectAction.VIEW);for(var item:visible){require(actor,item.project(),ProjectAction.VIEW);if(!parent.equals(raw(item.project()).parent()))throw new ProjectHierarchyConflictException();}
        var page=List.copyOf(visible.subList(0,Math.min(limit,visible.size())));boolean incomplete=!exhausted && visible.size()<=limit;String next=(visible.size()>limit || incomplete) && !page.isEmpty()?page.getLast().project().localId():null;
        return new ChildrenPage(page,next,incomplete);
    }
    @Override public Parent setParent(TrustedRequestContext actor, ProjectRef child, ProjectRef parent,long expectedRevision,UUID requestId) {
        Objects.requireNonNull(child);Objects.requireNonNull(requestId);if(expectedRevision<0 || expectedRevision==Long.MAX_VALUE)throw new IllegalArgumentException("revision required");
        if(parent!=null && (!child.tenantId().equals(parent.tenantId()) || child.equals(parent)))throw new IllegalArgumentException("invalid parent");
        require(actor,child,ProjectAction.MANAGE_PROJECT);if(parent!=null)require(actor,parent,ProjectAction.MANAGE_PROJECT);
        return transactions.execute(status->{
            var tenant=child.tenantId().value();jdbc.update("INSERT IGNORE INTO project_hierarchy_locks (tenant_id) VALUES (?)",tenant);
            jdbc.queryForObject("SELECT tenant_id FROM project_hierarchy_locks WHERE BINARY tenant_id=BINARY ? FOR UPDATE",String.class,tenant);
            require(actor,child,ProjectAction.MANAGE_PROJECT);if(parent!=null)require(actor,parent,ProjectAction.MANAGE_PROJECT);exists(child);if(parent!=null)exists(parent);
            var current=raw(child);if(current.parent()!=null)require(actor,current.parent(),ProjectAction.MANAGE_PROJECT);
            var receipts=jdbc.query("SELECT project_id,parent_id,expected_revision,resulting_revision,actor_issuer,actor_subject FROM project_hierarchy_changes WHERE BINARY tenant_id=BINARY ? AND request_id=?",(rs,n)->new Object[]{rs.getString(1),rs.getString(2),rs.getLong(3),rs.getLong(4),rs.getString(5),rs.getString(6)},tenant,requestId.toString());
            if(!receipts.isEmpty()) {var receipt=receipts.getFirst();if(!child.localId().equals(receipt[0]) || !Objects.equals(parent==null?null:parent.localId(),receipt[1]) || !Objects.equals(expectedRevision,receipt[2]) || !actor.subject().issuer().equals(receipt[4]) || !actor.subject().subject().equals(receipt[5]))throw new ProjectHierarchyConflictException();return new Parent(parent,(long)receipt[3]);}
            if(current.revision()!=expectedRevision)throw new ProjectHierarchyConflictException();
            var visited=new HashSet<String>();var ancestor=parent;
            while(ancestor!=null){if(ancestor.equals(child) || !visited.add(ancestor.localId()) || visited.size()>10000)throw new IllegalArgumentException("cyclic or excessively deep hierarchy");ancestor=raw(ancestor).parent();}
            long next=expectedRevision+1;
            jdbc.update("INSERT INTO project_hierarchy (tenant_id,project_id,parent_id,revision) VALUES (?,?,?,?) ON DUPLICATE KEY UPDATE parent_id=VALUES(parent_id),revision=VALUES(revision)",tenant,child.localId(),parent==null?null:parent.localId(),next);
            jdbc.update("INSERT INTO project_hierarchy_changes (tenant_id,request_id,project_id,previous_parent_id,parent_id,expected_revision,resulting_revision,actor_issuer,actor_subject,changed_at) VALUES (?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",tenant,requestId.toString(),child.localId(),current.parent()==null?null:current.parent().localId(),parent==null?null:parent.localId(),expectedRevision,next,actor.subject().issuer(),actor.subject().subject());
            return new Parent(parent,next);
        });
    }
}
