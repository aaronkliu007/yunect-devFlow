package com.yunect.devflow.code.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Project-authorized management of GitLab webhook credentials. */
public interface GitLabBindingPort {
 record Binding(UUID id, ProjectRef project, UUID repositoryId, long gitlabProjectId, LocalDateTime createdAt, LocalDateTime revokedAt) {}
 record Issued(Binding binding, String secret) {
  @Override public String toString() { return "Issued[binding=" + binding + ",secret=<redacted>]"; }
 }
 Issued create(TrustedRequestContext actor, ProjectRef project, UUID repository, long gitlabProjectId);
 List<Binding> list(TrustedRequestContext actor, ProjectRef project);
 Binding get(TrustedRequestContext actor, ProjectRef project, UUID repository);
 void revoke(TrustedRequestContext actor, ProjectRef project, UUID id);
}
