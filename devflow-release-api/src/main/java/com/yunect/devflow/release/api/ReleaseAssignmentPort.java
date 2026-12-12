package com.yunect.devflow.release.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
public interface ReleaseAssignmentPort {
 record Assignment(long sequence,UUID id,UUID versionId,long versionRevision,String versionName,String reviewerIssuer,String reviewerSubject,String state,String outcome,String rationale,Instant createdAt,Instant resolvedAt,String requesterSubject,String resolverSubject,String instructions,String basis,LocalDate dueDate,String requesterIssuer,String resolverIssuer){
  public Assignment(long sequence,UUID id,UUID versionId,long versionRevision,String versionName,String reviewerIssuer,String reviewerSubject,String state,String outcome,String rationale,Instant createdAt,Instant resolvedAt,String requesterSubject,String resolverSubject){this(sequence,id,versionId,versionRevision,versionName,reviewerIssuer,reviewerSubject,state,outcome,rationale,createdAt,resolvedAt,requesterSubject,resolverSubject,"","",null,null,null);}
 }
 record Summary(long versionRevision,long pending,long approved,long rejected,long cancelled,long unknown,long oldPending){}
 record Page(List<Assignment> items,Long next){public Page{items=List.copyOf(items);}}
 record Disposition(UUID assignmentId,long revision,boolean handled){}
 default Assignment assign(TrustedRequestContext actor,ProjectRef project,UUID version,long revision,UUID request,String issuer,String subject){return assign(actor,project,version,revision,request,issuer,subject,"","",null);}
 Assignment assign(TrustedRequestContext actor,ProjectRef project,UUID version,long revision,UUID request,String issuer,String subject,String instructions,String basis,LocalDate dueDate);
 Assignment respond(TrustedRequestContext actor,ProjectRef project,UUID assignment,UUID request,String outcome,String rationale);
 Assignment cancel(TrustedRequestContext actor,ProjectRef project,UUID assignment,UUID request);
 Assignment get(TrustedRequestContext actor,ProjectRef project,UUID assignment);
 Page mine(TrustedRequestContext actor,ProjectRef project,Long before,int limit);
 Page myRequestedResults(TrustedRequestContext actor,ProjectRef project,Long before,int limit);
 Map<UUID,Disposition> myDispositions(TrustedRequestContext actor,ProjectRef project,List<UUID> ids);
 Disposition setMyDisposition(TrustedRequestContext actor,ProjectRef project,UUID id,long expectedRevision,boolean handled,UUID requestId);
 Summary summary(TrustedRequestContext actor,ProjectRef project,UUID version);
 Page forVersion(TrustedRequestContext actor,ProjectRef project,UUID version,Long before,int limit);
}
