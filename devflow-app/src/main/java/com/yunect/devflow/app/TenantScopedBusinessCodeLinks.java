package com.yunect.devflow.app;
import com.yunect.devflow.code.api.BusinessCodeLinksPort;
import com.yunect.devflow.code.internal.BusinessCodeLinkQuery;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.Objects;
import java.util.UUID;

/** Routes code-owned links using the authenticated tenant; callers authorize objects. */
final class TenantScopedBusinessCodeLinks implements BusinessCodeLinksPort {
 private final TenantModuleDataSources sources;
 TenantScopedBusinessCodeLinks(TenantModuleDataSources sources){this.sources=Objects.requireNonNull(sources);}
 private BusinessCodeLinksPort delegate(TrustedRequestContext actor,ProjectRef project){Objects.requireNonNull(project);return new BusinessCodeLinkQuery(sources.require(actor,project.tenantId(),"code-reference"));}
 public Link activeLink(TrustedRequestContext a,ProjectRef p,String type,UUID id,UUID link){return delegate(a,p).activeLink(a,p,type,id,link);}
 public Page list(TrustedRequestContext a,ProjectRef p,String type,UUID id,UUID after,int limit){return delegate(a,p).list(a,p,type,id,after,limit);}
 public ProjectPage projectPage(TrustedRequestContext a,ProjectRef p,UUID after,int limit){return delegate(a,p).projectPage(a,p,after,limit);}
 public void revoke(TrustedRequestContext a,ProjectRef p,String type,UUID id,UUID link,UUID request,String reason,Runnable authorize){delegate(a,p).revoke(a,p,type,id,link,request,reason,authorize);}
}
