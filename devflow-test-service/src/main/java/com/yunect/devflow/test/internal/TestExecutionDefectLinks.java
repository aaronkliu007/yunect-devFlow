package com.yunect.devflow.test.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDateTime;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The test module owns links; the defect validator must use the work-item public contract. */
public final class TestExecutionDefectLinks {
    @FunctionalInterface public interface DefectValidator { void validate(TrustedRequestContext actor, ProjectRef project, UUID defect); }
    public record Link(UUID requestId, UUID executionId, UUID defectId, String actorIssuer, String actorSubject, LocalDateTime createdAt) {}
    public record Page(List<Link> items,UUID nextCursor){public Page{items=List.copyOf(items);}}
    public record Revocation(UUID requestId,String actorIssuer,String actorSubject,String reason,LocalDateTime revokedAt){}
    public record HistoryEntry(Link link,Revocation revocation){}
    public record HistoryPage(List<HistoryEntry> items,UUID nextCursor){public HistoryPage{items=List.copyOf(items);}}
    public record ExecutionReference(UUID linkId,UUID caseId,UUID executionId,long caseVersion,String caseTitle,String result,String actorIssuer,String actorSubject,LocalDateTime executedAt){}
    public record ReferencePage(List<ExecutionReference> items,UUID nextCursor){public ReferencePage{items=List.copyOf(items);}}
    private final JdbcTemplate jdbc; private final TransactionTemplate tx; private final ProjectAccessPort access; private final DefectValidator defects;
    public TestExecutionDefectLinks(DataSource ds, ProjectAccessPort access, DefectValidator defects) { this.jdbc=new JdbcTemplate(ds);this.tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.defects=Objects.requireNonNull(defects); }
    private void authorize(TrustedRequestContext actor,ProjectRef project,boolean edit){access.requireAccess(actor,project,ProjectAction.VIEW);if(edit)access.requireAccess(actor,project,ProjectAction.EXECUTE_TESTS);}
    private void requireExecution(ProjectRef project,UUID caseId,UUID execution){Objects.requireNonNull(caseId);Objects.requireNonNull(execution);var count=jdbc.queryForObject("SELECT COUNT(*) FROM test_executions e JOIN test_case_heads h ON h.id=e.case_id WHERE e.id=? AND e.case_id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ?",Integer.class,execution.toString(),caseId.toString(),project.tenantId().value(),project.localId());if(count==null || count!=1)throw new IllegalArgumentException("execution unavailable");}
    private List<Link> byRequest(UUID request){return jdbc.query("SELECT request_id,execution_id,defect_id,actor_issuer,actor_subject,created_at FROM test_execution_defect_links WHERE request_id=?",(r,n)->new Link(UUID.fromString(r.getString(1)),UUID.fromString(r.getString(2)),UUID.fromString(r.getString(3)),r.getString(4),r.getString(5),r.getTimestamp(6).toLocalDateTime()),request.toString());}
    private void requireActive(UUID request){var count=jdbc.queryForObject("SELECT COUNT(*) FROM test_execution_defect_links WHERE request_id=? AND revoked_at IS NULL",Integer.class,request.toString());if(count==null || count!=1)throw new TestManagementConflictException();}
    public Link link(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID execution,UUID request,UUID defect){
        authorize(actor,project,true);requireExecution(project,caseId,execution);Objects.requireNonNull(request);Objects.requireNonNull(defect);
        var previous=byRequest(request);if(!previous.isEmpty()){var row=previous.getFirst();if(!row.executionId().equals(execution)||!row.defectId().equals(defect)||!row.actorIssuer().equals(actor.subject().issuer())||!row.actorSubject().equals(actor.subject().subject()))throw new TestManagementConflictException();defects.validate(actor,project,defect);requireActive(request);authorize(actor,project,true);return row;}
        defects.validate(actor,project,defect);authorize(actor,project,true);
        try{jdbc.update("INSERT INTO test_execution_defect_links (request_id,execution_id,defect_id,actor_issuer,actor_subject,created_at) VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),execution.toString(),defect.toString(),actor.subject().issuer(),actor.subject().subject());}catch(DuplicateKeyException ignored){}
        var rows=byRequest(request);if(rows.isEmpty())throw new TestManagementConflictException();var row=rows.getFirst();if(!row.executionId().equals(execution)||!row.defectId().equals(defect)||!row.actorIssuer().equals(actor.subject().issuer())||!row.actorSubject().equals(actor.subject().subject()))throw new TestManagementConflictException();requireActive(request);authorize(actor,project,true);return row;
    }
    public Page page(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID execution,UUID after,int limit){
        authorize(actor,project,false);requireExecution(project,caseId,execution);
        if(limit<1 || limit>100)throw new IllegalArgumentException("invalid page size");
        var rows=jdbc.query("SELECT request_id,execution_id,defect_id,actor_issuer,actor_subject,created_at FROM test_execution_defect_links WHERE execution_id=? AND revoked_at IS NULL AND (? IS NULL OR request_id>?) ORDER BY request_id LIMIT ?",(r,n)->new Link(UUID.fromString(r.getString(1)),UUID.fromString(r.getString(2)),UUID.fromString(r.getString(3)),r.getString(4),r.getString(5),r.getTimestamp(6).toLocalDateTime()),execution.toString(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
        boolean more=rows.size()>limit;var items=more?rows.subList(0,limit):rows;for(var row:items)defects.validate(actor,project,row.defectId());authorize(actor,project,false);return new Page(items,more?items.getLast().requestId():null);
    }
    public Revocation unlink(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID execution,UUID link,UUID request,String reason){
        authorize(actor,project,true);requireExecution(project,caseId,execution);if(link==null || request==null || reason==null || reason.isBlank() || reason.length()>500)throw new IllegalArgumentException("removal reason required");String normalized=reason.trim();
        try{return tx.execute(status->{authorize(actor,project,true);var rows=jdbc.query("SELECT revoke_request_id,revoked_issuer,revoked_subject,revoke_reason,revoked_at FROM test_execution_defect_links WHERE request_id=? AND execution_id=? FOR UPDATE",(r,n)->{var id=r.getString(1);return id==null?Optional.<Revocation>empty():Optional.of(new Revocation(UUID.fromString(id),r.getString(2),r.getString(3),r.getString(4),r.getTimestamp(5).toLocalDateTime()));},link.toString(),execution.toString());if(rows.isEmpty())throw new IllegalArgumentException("link unavailable");var existing=rows.getFirst();if(existing.isPresent()){var value=existing.get();if(!value.requestId().equals(request)||!value.actorIssuer().equals(actor.subject().issuer())||!value.actorSubject().equals(actor.subject().subject())||!value.reason().equals(normalized))throw new TestManagementConflictException();return value;}jdbc.update("UPDATE test_execution_defect_links SET revoke_request_id=?,revoked_issuer=?,revoked_subject=?,revoke_reason=?,revoked_at=UTC_TIMESTAMP(6) WHERE request_id=?",request.toString(),actor.subject().issuer(),actor.subject().subject(),normalized,link.toString());return jdbc.queryForObject("SELECT revoke_request_id,revoked_issuer,revoked_subject,revoke_reason,revoked_at FROM test_execution_defect_links WHERE request_id=?",(r,n)->new Revocation(UUID.fromString(r.getString(1)),r.getString(2),r.getString(3),r.getString(4),r.getTimestamp(5).toLocalDateTime()),link.toString());});}catch(DuplicateKeyException conflict){throw new TestManagementConflictException();}
    }
    public HistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID execution,UUID after,int limit){
        authorize(actor,project,false);requireExecution(project,caseId,execution);if(limit<1 || limit>100)throw new IllegalArgumentException("invalid page size");
        var rows=jdbc.query("SELECT request_id,execution_id,defect_id,actor_issuer,actor_subject,created_at,revoke_request_id,revoked_issuer,revoked_subject,revoke_reason,revoked_at FROM test_execution_defect_links WHERE execution_id=? AND (? IS NULL OR request_id>?) ORDER BY request_id LIMIT ?",(r,n)->{var link=new Link(UUID.fromString(r.getString(1)),UUID.fromString(r.getString(2)),UUID.fromString(r.getString(3)),r.getString(4),r.getString(5),r.getTimestamp(6).toLocalDateTime());var id=r.getString(7);var revoked=id==null?null:new Revocation(UUID.fromString(id),r.getString(8),r.getString(9),r.getString(10),r.getTimestamp(11).toLocalDateTime());return new HistoryEntry(link,revoked);},execution.toString(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
        boolean more=rows.size()>limit;var items=more?rows.subList(0,limit):rows;for(var row:items)defects.validate(actor,project,row.link().defectId());authorize(actor,project,false);return new HistoryPage(items,more?items.getLast().link().requestId():null);
    }
    public ReferencePage byDefect(TrustedRequestContext actor,ProjectRef project,UUID defect,UUID after,int limit){
        authorize(actor,project,false);if(defect==null || limit<1 || limit>100)throw new IllegalArgumentException("invalid reference query");defects.validate(actor,project,defect);
        var rows=jdbc.query("SELECT l.request_id,e.case_id,e.id,e.case_version,v.title,e.result,e.actor_issuer,e.actor_subject,e.executed_at FROM test_execution_defect_links l JOIN test_executions e ON e.id=l.execution_id JOIN test_case_heads h ON h.id=e.case_id JOIN test_case_versions v ON v.case_id=e.case_id AND v.version=e.case_version WHERE l.defect_id=? AND l.revoked_at IS NULL AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND (? IS NULL OR l.request_id>?) ORDER BY l.request_id LIMIT ?",(r,n)->new ExecutionReference(UUID.fromString(r.getString(1)),UUID.fromString(r.getString(2)),UUID.fromString(r.getString(3)),r.getLong(4),r.getString(5),r.getString(6),r.getString(7),r.getString(8),r.getTimestamp(9).toLocalDateTime()),defect.toString(),project.tenantId().value(),project.localId(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
        boolean more=rows.size()>limit;var items=more?rows.subList(0,limit):rows;authorize(actor,project,false);defects.validate(actor,project,defect);return new ReferencePage(items,more?items.getLast().linkId():null);
    }
}
