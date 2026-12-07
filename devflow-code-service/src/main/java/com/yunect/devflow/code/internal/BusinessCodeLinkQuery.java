package com.yunect.devflow.code.internal;

import com.yunect.devflow.project.api.ProjectRef;
import java.time.LocalDateTime;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.dao.DuplicateKeyException;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.code.api.BusinessCodeLinksPort;

/** Code-owned storage; caller must authorize project and resolve the business object. */
public final class BusinessCodeLinkQuery implements BusinessCodeLinksPort {
    private final JdbcTemplate jdbc;private final TransactionTemplate transactions;
    public BusinessCodeLinkQuery(DataSource ds){jdbc=new JdbcTemplate(ds);transactions=new TransactionTemplate(new DataSourceTransactionManager(ds));}
    @Override public Link activeLink(TrustedRequestContext actor,ProjectRef project,String type,UUID objectId,UUID linkId){return activeLink(project,type,objectId,linkId);}
    @Override public Page list(TrustedRequestContext actor,ProjectRef project,String type,UUID id,UUID after,int limit){return list(project,type,id,after,limit);}
    @Override public ProjectPage projectPage(TrustedRequestContext actor,ProjectRef project,UUID after,int limit){return projectPage(project,after,limit);}
    public Link activeLink(ProjectRef project,String type,UUID objectId,UUID linkId){if(objectId==null||linkId==null)throw new IllegalArgumentException("link required");return jdbc.query("SELECT id,event_id,revision,commit_url,repository_url,created_at FROM code_business_object_links WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND object_type=? AND object_id=? AND id=? AND revoked_at IS NULL",(r,n)->new Link(UUID.fromString(r.getString(1)),UUID.fromString(r.getString(2)),r.getString(3),r.getString(4),r.getString(5),r.getTimestamp(6).toLocalDateTime(),null,null,null),project.tenantId().value(),project.localId(),type,objectId.toString(),linkId.toString()).stream().findFirst().orElseThrow(CodeReferenceConflictException::new);}
    public Page list(ProjectRef project,String type,UUID id,UUID after,int limit){
        if(limit<1||limit>100)throw new IllegalArgumentException("invalid page size");
        var args=new ArrayList<Object>(List.of(project.tenantId().value(),project.localId(),type,id.toString()));String position="";
        if(after!=null){var anchor=jdbc.query("SELECT created_at FROM code_business_object_links WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND object_type=? AND object_id=? AND id=?",(r,n)->r.getTimestamp(1),project.tenantId().value(),project.localId(),type,id.toString(),after.toString());if(anchor.size()!=1)throw new CodeReferenceConflictException();position=" AND (created_at < ? OR (created_at = ? AND id < ?))";args.add(anchor.getFirst());args.add(anchor.getFirst());args.add(after.toString());}
        args.add(limit+1);var rows=jdbc.query("SELECT id,event_id,revision,commit_url,repository_url,created_at,revoked_at,revoke_reason,revoke_subject FROM code_business_object_links WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND object_type=? AND object_id=?"+position+" ORDER BY created_at DESC,id DESC LIMIT ?",(r,n)->new Link(UUID.fromString(r.getString(1)),UUID.fromString(r.getString(2)),r.getString(3),r.getString(4),r.getString(5),r.getTimestamp(6).toLocalDateTime(),r.getTimestamp(7)==null?null:r.getTimestamp(7).toLocalDateTime(),r.getString(8),r.getString(9)),args.toArray());
        var selected=rows.size()>limit?rows.subList(0,limit):rows;return new Page(selected,rows.size()>limit?selected.getLast().id():null);
    }
    public ProjectPage projectPage(ProjectRef project, UUID after, int limit) {
        if(limit<1 || limit>100) throw new IllegalArgumentException("invalid page size");
        var args=new ArrayList<Object>(List.of(project.tenantId().value(),project.localId()));String position="";
        if(after!=null){var anchor=jdbc.query("SELECT created_at FROM code_business_object_links WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id=?",(r,n)->r.getTimestamp(1),project.tenantId().value(),project.localId(),after.toString());if(anchor.size()!=1)throw new CodeReferenceConflictException();position=" AND (created_at<? OR (created_at=? AND id<?))";args.add(anchor.getFirst());args.add(anchor.getFirst());args.add(after.toString());}
        args.add(limit+1);var rows=jdbc.query("SELECT object_type,object_id,id,event_id,revision,commit_url,repository_url,created_at FROM code_business_object_links WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND revoked_at IS NULL"+position+" ORDER BY created_at DESC,id DESC LIMIT ?",(r,n)->new ProjectLink(r.getString(1),UUID.fromString(r.getString(2)),new Link(UUID.fromString(r.getString(3)),UUID.fromString(r.getString(4)),r.getString(5),r.getString(6),r.getString(7),r.getTimestamp(8).toLocalDateTime(),null,null,null)),args.toArray());
        var selected=rows.size()>limit?rows.subList(0,limit):rows;return new ProjectPage(selected,rows.size()>limit?selected.getLast().link().id():null);
    }
    public void revoke(TrustedRequestContext actor,ProjectRef project,String type,UUID objectId,UUID linkId,UUID requestId,String reason,Runnable authorize){
        if(linkId==null||requestId==null||reason==null||reason.isBlank()||reason.length()>1000)throw new IllegalArgumentException("reason and request required");Objects.requireNonNull(authorize);authorize.run();
        try{transactions.executeWithoutResult(status->{authorize.run();var rows=jdbc.query("SELECT revoke_request,revoke_reason,revoke_issuer,revoke_subject FROM code_business_object_links WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND object_type=? AND object_id=? AND id=? FOR UPDATE",(r,n)->new String[]{r.getString(1),r.getString(2),r.getString(3),r.getString(4)},project.tenantId().value(),project.localId(),type,objectId.toString(),linkId.toString());if(rows.size()!=1)throw new CodeReferenceConflictException();var prior=rows.getFirst();if(prior[0]!=null){if(!prior[0].equals(requestId.toString())||!Objects.equals(prior[1],reason)||!Objects.equals(prior[2],actor.subject().issuer())||!Objects.equals(prior[3],actor.subject().subject()))throw new CodeReferenceConflictException();return;}jdbc.update("UPDATE code_business_object_links SET revoked_at=UTC_TIMESTAMP(6),revoke_reason=?,revoke_issuer=?,revoke_subject=?,revoke_request=? WHERE id=?",reason,actor.subject().issuer(),actor.subject().subject(),requestId.toString(),linkId.toString());});}catch(DuplicateKeyException duplicate){throw new CodeReferenceConflictException();}
    }
}
