package com.yunect.devflow.app;
import com.yunect.devflow.code.internal.*;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.security.api.TenantId;
import java.util.Objects;
import java.util.UUID;

/** Uses untrusted tenant only to choose a store; the binding and token establish authority. */
final class TenantScopedGitLabWebhook implements GitLabWebhookFilter.Resolver {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;
 TenantScopedGitLabWebhook(TenantModuleDataSources sources,ProjectAccessPort access){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);}
 public GitLabWebhookFilter.Services resolve(String tenant,UUID id,String secret){
  if(tenant==null||!tenant.matches("[a-z0-9][a-z0-9_-]{0,63}"))throw new SecurityException("invalid webhook credential");
  var source=sources.codeSourceForWebhook(new TenantId(tenant));var bindings=new GitLabBindingService(source,access);
  var binding=bindings.authenticate(id,secret);
  if(!binding.project().tenantId().value().equals(tenant))throw new SecurityException("invalid webhook credential");
  return new GitLabWebhookFilter.Services(bindings,new GitLabPushIngestor(source,access),new GitLabPipelineEvents(source,access));
 }
}
