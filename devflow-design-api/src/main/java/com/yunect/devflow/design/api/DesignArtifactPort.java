package com.yunect.devflow.design.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.*;
import java.util.*;

public interface DesignArtifactPort extends DesignArtifactSearchPort,DesignReviewQueryPort {
 DesignArtifactVersion create(TrustedRequestContext a,ProjectRef p,UUID id,UUID requirement,long version,String title,String url,String notes);
 DesignArtifactVersion revise(TrustedRequestContext a,ProjectRef p,UUID id,long previous,UUID requirement,long version,String title,String url,String notes);
 DesignArtifactVersion get(TrustedRequestContext a,ProjectRef p,UUID id,long version);
 DesignArtifactPage forRequirement(TrustedRequestContext a,ProjectRef p,UUID requirement,UUID after,int limit);
 DesignArtifactHistoryPage history(TrustedRequestContext a,ProjectRef p,UUID id,Long before,int limit);
 DesignReview requestReview(TrustedRequestContext a,ProjectRef p,UUID artifact,UUID id,long version,SubjectRef reviewer);
 DesignReviewPage reviewHistory(TrustedRequestContext a,ProjectRef p,UUID artifact,UUID after,int limit);
 DesignReview myReview(TrustedRequestContext a,ProjectRef p,UUID id);
 List<DesignReviewAction> reviewActions(TrustedRequestContext a,ProjectRef p,UUID id);
 DesignReview transferReview(TrustedRequestContext a,ProjectRef p,UUID id,UUID request,SubjectRef reviewer,String reason);
 DesignReview cancelReview(TrustedRequestContext a,ProjectRef p,UUID id,UUID request,String reason);
 DesignReview submitReview(TrustedRequestContext a,ProjectRef p,UUID id,UUID request,String decision,String notes);
}
