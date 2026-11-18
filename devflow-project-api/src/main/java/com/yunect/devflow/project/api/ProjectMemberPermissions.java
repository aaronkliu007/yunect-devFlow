package com.yunect.devflow.project.api;

import java.util.Set;

public record ProjectMemberPermissions(String issuer, String subject, Set<ProjectAction> permissions, long revision) {}
