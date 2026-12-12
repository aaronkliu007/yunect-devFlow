package com.yunect.devflow.design.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
public interface DesignReviewQueryPort {DesignReviewPage myReviews(TrustedRequestContext actor,ProjectRef project,UUID after,int limit); DesignReviewPage myRequestedReviewResults(TrustedRequestContext actor,ProjectRef project,UUID after,int limit); }
