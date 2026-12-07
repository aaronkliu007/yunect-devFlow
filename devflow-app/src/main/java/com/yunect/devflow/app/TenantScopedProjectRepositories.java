package com.yunect.devflow.app;

import com.yunect.devflow.code.api.ProjectRepositoryPort;
import com.yunect.devflow.code.internal.ProjectRepositoryCatalog;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.Objects;
import java.util.UUID;

/** Routes each project repository operation to its tenant's code resource. */
final class TenantScopedProjectRepositories implements ProjectRepositoryPort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;
 TenantScopedProjectRepositories(TenantModuleDataSources sources,ProjectAccessPort access){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);}
 private ProjectRepositoryPort delegate(TrustedRequestContext actor,ProjectRef project){Objects.requireNonNull(project);return new ProjectRepositoryCatalog(sources.require(actor,project.tenantId(),"code-reference"),access);}
 public Page list(TrustedRequestContext a,ProjectRef p){return delegate(a,p).list(a,p);}
 public SearchPage page(TrustedRequestContext a,ProjectRef p,UUID after,int limit,String keyword){return delegate(a,p).page(a,p,after,limit,keyword);}
 public SearchPage history(TrustedRequestContext a,ProjectRef p,UUID after,int limit,String keyword){return delegate(a,p).history(a,p,after,limit,keyword);}
 public Repository add(TrustedRequestContext a,ProjectRef p,UUID id,String name,String url){return delegate(a,p).add(a,p,id,name,url);}
 public Repository archive(TrustedRequestContext a,ProjectRef p,UUID id,UUID request){return delegate(a,p).archive(a,p,id,request);}
}
