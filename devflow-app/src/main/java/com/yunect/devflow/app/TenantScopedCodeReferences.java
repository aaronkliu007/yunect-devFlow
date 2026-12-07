package com.yunect.devflow.app;
import com.yunect.devflow.code.api.CodeReferencePort;
import com.yunect.devflow.code.internal.CodeReferenceService;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.WorkItemId;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import java.util.Objects;
import java.util.UUID;

final class TenantScopedCodeReferences implements CodeReferencePort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final WorkItemQueryService items;
 TenantScopedCodeReferences(TenantModuleDataSources sources,ProjectAccessPort access,WorkItemQueryService items){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.items=Objects.requireNonNull(items);}
 private CodeReferencePort delegate(TrustedRequestContext actor,ProjectRef project){Objects.requireNonNull(project);return new CodeReferenceService(sources.require(actor,project.tenantId(),"code-reference"),access,(a,p,id)->items.get(a,p,new WorkItemId(id)));}
 public Reference activeGitLabReference(TrustedRequestContext a,ProjectRef p,UUID item,UUID id){return delegate(a,p).activeGitLabReference(a,p,item,id);}
 public Reference create(TrustedRequestContext a,ProjectRef p,UUID item,UUID id,String repository,String revision,String url){return delegate(a,p).create(a,p,item,id,repository,revision,url);}
 public Page page(TrustedRequestContext a,ProjectRef p,UUID item,UUID after,int limit){return delegate(a,p).page(a,p,item,after,limit);}
 public ProjectPage projectPage(TrustedRequestContext a,ProjectRef p,UUID after,int limit){return delegate(a,p).projectPage(a,p,after,limit);}
 public Reference revoke(TrustedRequestContext a,ProjectRef p,UUID item,UUID id,UUID request,String reason){return delegate(a,p).revoke(a,p,item,id,request,reason);}
}
