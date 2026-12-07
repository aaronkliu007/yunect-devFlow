package com.yunect.devflow.test.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Test execution and defect associations, owned by the test module. */
public interface TestExecutionDefectPort {
 record Link(UUID requestId,UUID executionId,UUID defectId,String actorIssuer,String actorSubject,LocalDateTime createdAt) {}
 record Page(List<Link> items,UUID nextCursor){public Page{items=List.copyOf(items);}}
 record Revocation(UUID requestId,String actorIssuer,String actorSubject,String reason,LocalDateTime revokedAt){}
 record HistoryEntry(Link link,Revocation revocation){}
 record HistoryPage(List<HistoryEntry> items,UUID nextCursor){public HistoryPage{items=List.copyOf(items);}}
 record ExecutionReference(UUID linkId,UUID caseId,UUID executionId,long caseVersion,String caseTitle,String result,String actorIssuer,String actorSubject,LocalDateTime executedAt){}
 record ReferencePage(List<ExecutionReference> items,UUID nextCursor){public ReferencePage{items=List.copyOf(items);}}
 Link link(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID execution,UUID request,UUID defect);
 Page page(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID execution,UUID after,int limit);
 Revocation unlink(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID execution,UUID link,UUID request,String reason);
 HistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID caseId,UUID execution,UUID after,int limit);
 ReferencePage byDefect(TrustedRequestContext actor,ProjectRef project,UUID defect,UUID after,int limit);
}
