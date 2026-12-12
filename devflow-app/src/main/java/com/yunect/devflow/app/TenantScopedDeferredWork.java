package com.yunect.devflow.app;
import com.yunect.devflow.personal.api.DeferredWorkPort;
import com.yunect.devflow.personal.internal.DeferredWorkService;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.util.*;

/** The caller supplies an authenticated subject; project access is checked before selecting storage. */
final class TenantScopedDeferredWork implements DeferredWorkPort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final WorkItemQueryService items;
 TenantScopedDeferredWork(TenantModuleDataSources sources,ProjectAccessPort access,WorkItemQueryService items){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.items=Objects.requireNonNull(items);}
 private TrustedRequestContext context(SubjectRef user,ProjectRef project){var actor=new TrustedRequestContext(Objects.requireNonNull(user),project.tenantId(),"personal-deferred-work");access.requireAccess(actor,project,ProjectAction.VIEW);return actor;}
 private DeferredWorkPort service(TrustedRequestContext actor,ProjectRef project){return new DeferredWorkService(sources.require(actor,project.tenantId(),"personal-workbench"));}
 public Set<UUID> find(SubjectRef user,String tenant,String project,List<UUID> ids){var p=new ProjectRef(new TenantId(tenant),project);var actor=context(user,p);var result=service(actor,p).find(user,tenant,project,ids);access.requireAccess(actor,p,ProjectAction.VIEW);return result;}
 public void set(SubjectRef user,String tenant,String project,UUID id,UUID requestId,boolean deferred){var p=new ProjectRef(new TenantId(tenant),project);var actor=context(user,p);var item=items.get(actor,p,new WorkItemId(id));if(!user.issuer().equals(item.assigneeIssuer())||!user.subject().equals(item.assigneeSubject()))throw new ProjectAccessDeniedException("not assigned");access.requireAccess(actor,p,ProjectAction.VIEW);service(actor,p).set(user,tenant,project,id,requestId,deferred);}
 public Map<UUID,State> states(SubjectRef user,String tenant,String project,List<UUID> ids){var p=new ProjectRef(new TenantId(tenant),project);var actor=context(user,p);var result=service(actor,p).states(user,tenant,project,ids);access.requireAccess(actor,p,ProjectAction.VIEW);return result;}
 public void set(SubjectRef user,String tenant,String project,UUID id,UUID requestId,boolean deferred,java.time.LocalDate resumeOn){var p=new ProjectRef(new TenantId(tenant),project);var actor=context(user,p);var item=items.get(actor,p,new WorkItemId(id));if(!user.issuer().equals(item.assigneeIssuer())||!user.subject().equals(item.assigneeSubject()))throw new ProjectAccessDeniedException("not assigned");access.requireAccess(actor,p,ProjectAction.VIEW);service(actor,p).set(user,tenant,project,id,requestId,deferred,resumeOn);}
}
