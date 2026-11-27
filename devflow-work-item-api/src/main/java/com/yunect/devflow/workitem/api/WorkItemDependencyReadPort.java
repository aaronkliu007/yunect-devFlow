package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface WorkItemDependencyReadPort {
 record Summary(int total,int unfinished,int unknown){}
 Map<UUID,Summary> summary(TrustedRequestContext actor,ProjectRef project,List<UUID> items);
}
