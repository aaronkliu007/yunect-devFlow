package com.yunect.devflow.app;

import com.yunect.devflow.code.api.GitLabBindingPort;
import com.yunect.devflow.code.internal.GitLabBindingService;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

final class TenantScopedGitLabBindings implements GitLabBindingPort {
 private final TenantModuleDataSources sources;
 private final ProjectAccessPort access;
 TenantScopedGitLabBindings(TenantModuleDataSources sources, ProjectAccessPort access) { this.sources=Objects.requireNonNull(sources); this.access=Objects.requireNonNull(access); }
 private GitLabBindingPort delegate(TrustedRequestContext actor, ProjectRef project) { Objects.requireNonNull(project); return new GitLabBindingService(sources.require(actor,project.tenantId(),"code-reference"),access); }
 public Issued create(TrustedRequestContext actor,ProjectRef project,UUID repository,long id) { return delegate(actor,project).create(actor,project,repository,id); }
 public List<Binding> list(TrustedRequestContext actor,ProjectRef project) { return delegate(actor,project).list(actor,project); }
 public Binding get(TrustedRequestContext actor,ProjectRef project,UUID repository) { return delegate(actor,project).get(actor,project,repository); }
 public void revoke(TrustedRequestContext actor,ProjectRef project,UUID id) { delegate(actor,project).revoke(actor,project,id); }
}
