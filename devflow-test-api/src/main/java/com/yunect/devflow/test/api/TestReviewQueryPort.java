package com.yunect.devflow.test.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
public interface TestReviewQueryPort { TestReviewPage myReviews(TrustedRequestContext actor, ProjectRef project, UUID after, int limit); }
