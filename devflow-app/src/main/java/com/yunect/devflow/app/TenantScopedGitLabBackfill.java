package com.yunect.devflow.app;
import com.yunect.devflow.code.api.GitLabBackfillPort;
import com.yunect.devflow.code.internal.GitLabBackfillService;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.*;

final class TenantScopedGitLabBackfill implements GitLabBackfillPort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final GitLabBackfillService.Source compare;
 TenantScopedGitLabBackfill(TenantModuleDataSources sources,ProjectAccessPort access,GitLabBackfillService.Source compare){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.compare=Objects.requireNonNull(compare);}
 public Recovery recover(TrustedRequestContext actor,ProjectRef project,UUID repository,UUID event){Objects.requireNonNull(project);return new GitLabBackfillService(sources.require(actor,project.tenantId(),"code-reference"),access,compare).recover(actor,project,repository,event);}
}
