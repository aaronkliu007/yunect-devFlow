package com.yunect.devflow.design.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
import java.util.List;
import java.util.Map;
public interface DesignReviewQueryPort {DesignReviewPage myReviews(TrustedRequestContext actor,ProjectRef project,UUID after,int limit); Map<UUID,DesignReviewDisposition> myReviewDispositions(TrustedRequestContext actor,ProjectRef project,List<UUID> ids); DesignReviewDisposition setMyReviewDisposition(TrustedRequestContext actor,ProjectRef project,UUID reviewId,long expectedRevision,boolean handled,UUID requestId); DesignReviewPage myRequestedReviewResults(TrustedRequestContext actor,ProjectRef project,UUID after,int limit); }
