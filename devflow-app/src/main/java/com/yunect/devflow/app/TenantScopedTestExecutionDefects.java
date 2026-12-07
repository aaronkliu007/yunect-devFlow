package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.test.api.TestExecutionDefectPort;
import com.yunect.devflow.test.internal.TestExecutionDefectLinks;
import com.yunect.devflow.workitem.api.WorkItemId;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import com.yunect.devflow.workitem.api.WorkItemType;
import java.util.Objects;
import java.util.UUID;

/** Prototype: test data routes by tenant; the supplied access and work-item ports must also be tenant scoped. */
final class TenantScopedTestExecutionDefects implements TestExecutionDefectPort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final WorkItemQueryService workItems;
 TenantScopedTestExecutionDefects(TenantModuleDataSources sources,ProjectAccessPort access,WorkItemQueryService workItems){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.workItems=Objects.requireNonNull(workItems);}
 private TestExecutionDefectPort delegate(TrustedRequestContext actor,ProjectRef project){
  Objects.requireNonNull(project);return new TestExecutionDefectLinks(sources.require(actor,project.tenantId(),"test-management"),access,(a,p,id)->{
   if(workItems.get(a,p,new WorkItemId(id)).type()!=WorkItemType.DEFECT)throw new IllegalArgumentException("work item is not a defect");
  });
 }
 @Override public Link link(TrustedRequestContext a,ProjectRef p,UUID c,UUID e,UUID r,UUID d){return delegate(a,p).link(a,p,c,e,r,d);}
 @Override public Page page(TrustedRequestContext a,ProjectRef p,UUID c,UUID e,UUID after,int limit){return delegate(a,p).page(a,p,c,e,after,limit);}
 @Override public Revocation unlink(TrustedRequestContext a,ProjectRef p,UUID c,UUID e,UUID link,UUID request,String reason){return delegate(a,p).unlink(a,p,c,e,link,request,reason);}
 @Override public HistoryPage history(TrustedRequestContext a,ProjectRef p,UUID c,UUID e,UUID after,int limit){return delegate(a,p).history(a,p,c,e,after,limit);}
 @Override public ReferencePage byDefect(TrustedRequestContext a,ProjectRef p,UUID defect,UUID after,int limit){return delegate(a,p).byDefect(a,p,defect,after,limit);}
}
