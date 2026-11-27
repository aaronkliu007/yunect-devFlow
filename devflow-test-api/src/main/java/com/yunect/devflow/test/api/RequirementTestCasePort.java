package com.yunect.devflow.test.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;

public interface RequirementTestCasePort {
    record Entry(UUID id,long version,String title,Long requirementVersion) {}
    record Page(List<Entry> items,UUID nextCursor) { public Page { items=List.copyOf(items); } }
    record Summary(long currentVersion,long olderVersion,long newerVersion,long unknownVersion) {}
    Page requirementCases(TrustedRequestContext actor,ProjectRef project,UUID requirementId,UUID after,int limit);
    Summary requirementCaseSummary(TrustedRequestContext actor,ProjectRef project,UUID requirementId,long requirementVersion);
}
