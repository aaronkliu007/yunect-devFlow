package com.yunect.devflow.app;
import com.yunect.devflow.code.api.*;
import com.yunect.devflow.code.internal.GitLabPipelineEvents;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.Objects;
import java.util.UUID;

final class TenantScopedGitLabPipelineQuery implements GitLabPipelineQueryPort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;
 TenantScopedGitLabPipelineQuery(TenantModuleDataSources sources,ProjectAccessPort access){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);}
 private GitLabPipelineQueryPort delegate(TrustedRequestContext actor,ProjectRef project){Objects.requireNonNull(project);return new GitLabPipelineEvents(sources.require(actor,project.tenantId(),"code-reference"),access);}
 public Page list(TrustedRequestContext a,ProjectRef p,UUID repo,String revision){return delegate(a,p).list(a,p,repo,revision);}
 public Page forReference(TrustedRequestContext a,ProjectRef p,UUID item,UUID ref,CodeReferencePort references){return delegate(a,p).forReference(a,p,item,ref,references);}
 public Page forBusinessReference(TrustedRequestContext a,ProjectRef p,String type,UUID item,UUID link,BusinessCodeLinksPort links,Runnable authorize){return delegate(a,p).forBusinessReference(a,p,type,item,link,links,authorize);}
}
