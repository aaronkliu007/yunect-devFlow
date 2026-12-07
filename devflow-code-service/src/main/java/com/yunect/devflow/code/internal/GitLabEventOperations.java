package com.yunect.devflow.code.internal;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;

/** Operations used by project administrators to inspect and retry push events. */
public interface GitLabEventOperations {
 GitLabEventQuery.Page page(TrustedRequestContext actor,ProjectRef project,UUID repo,UUID after,int limit);
 List<GitLabPushIngestor.Commit> commits(TrustedRequestContext actor,ProjectRef project,UUID repo,UUID event);
 List<GitLabEventQuery.Candidate> candidates(TrustedRequestContext actor,ProjectRef project,UUID repo,UUID event);
 List<GitLabEventQuery.TypedCandidate> typedCandidates(TrustedRequestContext actor,ProjectRef project,UUID repo,UUID event);
 GitLabEventQuery.RetryPage retryHistory(TrustedRequestContext actor,ProjectRef project,UUID repo,UUID event,UUID before,int limit);
 GitLabEventQuery.ReextractResult reextract(TrustedRequestContext actor,ProjectRef project,UUID repo,UUID event);
 void retryTyped(TrustedRequestContext actor,ProjectRef project,UUID repo,UUID event,String revision,String type,long number,UUID requestId);
 GitLabEventQuery.Source source(TrustedRequestContext actor,ProjectRef project,UUID repo,UUID event,String revision);
}
