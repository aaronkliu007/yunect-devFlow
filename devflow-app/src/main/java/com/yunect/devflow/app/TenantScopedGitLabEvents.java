package com.yunect.devflow.app;

import com.yunect.devflow.code.internal.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.*;

/** Routes administrative event operations to the authenticated tenant's code store. */
final class TenantScopedGitLabEvents implements GitLabEventOperations {
 private final TenantModuleDataSources sources; private final ProjectAccessPort access;
 TenantScopedGitLabEvents(TenantModuleDataSources sources,ProjectAccessPort access){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);}
 private GitLabEventOperations delegate(TrustedRequestContext a,ProjectRef p){Objects.requireNonNull(p);return new GitLabEventQuery(sources.require(a,p.tenantId(),"code-reference"),access);}
 public GitLabEventQuery.Page page(TrustedRequestContext a,ProjectRef p,UUID r,UUID after,int limit){return delegate(a,p).page(a,p,r,after,limit);}
 public List<GitLabPushIngestor.Commit> commits(TrustedRequestContext a,ProjectRef p,UUID r,UUID e){return delegate(a,p).commits(a,p,r,e);}
 public List<GitLabEventQuery.Candidate> candidates(TrustedRequestContext a,ProjectRef p,UUID r,UUID e){return delegate(a,p).candidates(a,p,r,e);}
 public List<GitLabEventQuery.TypedCandidate> typedCandidates(TrustedRequestContext a,ProjectRef p,UUID r,UUID e){return delegate(a,p).typedCandidates(a,p,r,e);}
 public GitLabEventQuery.RetryPage retryHistory(TrustedRequestContext a,ProjectRef p,UUID r,UUID e,UUID before,int limit){return delegate(a,p).retryHistory(a,p,r,e,before,limit);}
 public GitLabEventQuery.ReextractResult reextract(TrustedRequestContext a,ProjectRef p,UUID r,UUID e){return delegate(a,p).reextract(a,p,r,e);}
 public void retryTyped(TrustedRequestContext a,ProjectRef p,UUID r,UUID e,String revision,String type,long number,UUID request){delegate(a,p).retryTyped(a,p,r,e,revision,type,number,request);}
 public GitLabEventQuery.Source source(TrustedRequestContext a,ProjectRef p,UUID r,UUID e,String revision){return delegate(a,p).source(a,p,r,e,revision);}
}
