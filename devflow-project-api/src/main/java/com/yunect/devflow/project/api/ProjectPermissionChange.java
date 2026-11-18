package com.yunect.devflow.project.api;

import java.time.Instant;
import java.util.Set;

public record ProjectPermissionChange(String actorIssuer, String actorSubject, String targetIssuer, String targetSubject,
                                      Set<ProjectAction> previousPermissions, Set<ProjectAction> permissions, long revision, Instant occurredAt) {}
