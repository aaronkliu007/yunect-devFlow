package com.yunect.devflow.test.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDateTime;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

/** The test module owns links; the defect validator must use the work-item public contract. */
public final class TestExecutionDefectLinks {
    @FunctionalInterface public interface DefectValidator { void validate(TrustedRequestContext actor, ProjectRef project, UUID defect); }
    public record Link(UUID requestId, UUID executionId, UUID defectId, String actorIssuer, String actorSubject, LocalDateTime createdAt) {}
    public record Page(List<Link> items,UUID nextCursor){public Page{items=List.copyOf(items);}}
    private final JdbcTemplate jdbc; private final ProjectAccessPort access; private final DefectValidator defects;
    public TestExecutionDefectLinks(DataSource ds, ProjectAccessPort access, DefectValidator defects) { this.jdbc=new JdbcTemplate(ds);this.access=Objects.requireNonNull(access);this.defects=Objects.requireNonNull(defects); }
    private void authorize(TrustedRequestContext actor,ProjectRef project,boolean edit){access.requireAccess(actor,project,ProjectAction.VIEW);if(edit)access.requireAccess(actor,project,ProjectAction.EXECUTE_TESTS);}
    private void requireExecution(ProjectRef project,UUID caseId,UUID execution){Objects.requireNonNull(caseId);Objects.requireNonNull(execution);var count=jdbc.queryForObject("SELECT COUNT(*) FROM test_executions e JOIN test_case_heads h ON h.id=e.case_id WHERE e.id=? AND e.case_id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ?",Integer.class,execution.toString(),caseId.toString(),project.tenantId().value(),project.localId());if(count==null || count!=1)throw new IllegalArgumentException("execution unavailable");}
    private List<Link> byRequest(UUID request){return jdbc.query("SELECT request_id,execution_id,defect_id,actor_issuer,actor_subject,created_at FROM test_execution_defect_links WHERE request_id=?",(r,n)->new Link(UUID.fromString(r.getString(1)),UUID.fromString(r.getString(2)),UUID.fromString(r.getString(3)),r.getString(4),r.getString(5),r.getTimestamp(6).toLocalDateTime()),request.toString());}
    public Link link(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID execution,UUID request,UUID defect){
        authorize(actor,project,true);requireExecution(project,caseId,execution);Objects.requireNonNull(request);Objects.requireNonNull(defect);
        var previous=byRequest(request);if(!previous.isEmpty()){var row=previous.getFirst();if(!row.executionId().equals(execution)||!row.defectId().equals(defect)||!row.actorIssuer().equals(actor.subject().issuer())||!row.actorSubject().equals(actor.subject().subject()))throw new TestManagementConflictException();defects.validate(actor,project,defect);return row;}
        defects.validate(actor,project,defect);authorize(actor,project,true);
        try{jdbc.update("INSERT INTO test_execution_defect_links VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),execution.toString(),defect.toString(),actor.subject().issuer(),actor.subject().subject());}catch(DuplicateKeyException ignored){}
        var rows=byRequest(request);if(rows.isEmpty())throw new TestManagementConflictException();var row=rows.getFirst();if(!row.executionId().equals(execution)||!row.defectId().equals(defect)||!row.actorIssuer().equals(actor.subject().issuer())||!row.actorSubject().equals(actor.subject().subject()))throw new TestManagementConflictException();return row;
    }
    public Page page(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID execution,UUID after,int limit){
        authorize(actor,project,false);requireExecution(project,caseId,execution);
        if(limit<1 || limit>100)throw new IllegalArgumentException("invalid page size");
        var rows=jdbc.query("SELECT request_id,execution_id,defect_id,actor_issuer,actor_subject,created_at FROM test_execution_defect_links WHERE execution_id=? AND (? IS NULL OR request_id>?) ORDER BY request_id LIMIT ?",(r,n)->new Link(UUID.fromString(r.getString(1)),UUID.fromString(r.getString(2)),UUID.fromString(r.getString(3)),r.getString(4),r.getString(5),r.getTimestamp(6).toLocalDateTime()),execution.toString(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
        boolean more=rows.size()>limit;var items=more?rows.subList(0,limit):rows;for(var row:items)defects.validate(actor,project,row.defectId());authorize(actor,project,false);return new Page(items,more?items.getLast().requestId():null);
    }
}
