package com.yunect.devflow.project.api;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
public interface ProjectMilestoneReadPort { ProjectMilestone get(TrustedRequestContext actor,ProjectRef project,UUID id); }
