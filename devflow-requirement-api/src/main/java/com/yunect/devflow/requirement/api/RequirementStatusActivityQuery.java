package com.yunect.devflow.requirement.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
public interface RequirementStatusActivityQuery { List<RequirementStatusActivity> recentStatusChanges(TrustedRequestContext actor, ProjectRef project, int limit); }
