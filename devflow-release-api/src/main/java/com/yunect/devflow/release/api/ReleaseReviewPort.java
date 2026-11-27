package com.yunect.devflow.release.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.Instant;
import java.util.*;
public interface ReleaseReviewPort {
 record Review(long sequence,UUID requestId,UUID versionId,long versionRevision,String versionName,String outcome,String rationale,String evidence,String actorIssuer,String actorSubject,Instant createdAt){}
 record Page(List<Review> items,Long next){public Page{items=List.copyOf(items);}}
 Review record(TrustedRequestContext actor,ProjectRef project,UUID versionId,long revision,UUID requestId,String outcome,String rationale,String evidence);
 Page list(TrustedRequestContext actor,ProjectRef project,UUID versionId,Long before,int limit);
}
