package com.yunect.devflow.project.api;

import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDate;
import java.util.UUID;

/** Project-owned version operations; callers do not access project storage directly. */
public interface ProjectReleaseVersionService extends ProjectReleaseVersionReadPort {
    ProjectReleaseVersion create(TrustedRequestContext actor,ProjectRef project,UUID id,String name,LocalDate date);
    ProjectReleaseVersion revise(TrustedRequestContext actor,ProjectRef project,UUID id,long expected,UUID request,String name,LocalDate date);
    ProjectReleaseVersion transition(TrustedRequestContext actor,ProjectRef project,UUID id,long expected,UUID request,String target);
    ProjectReleaseVersionPage list(TrustedRequestContext actor,ProjectRef project,UUID after,int limit);
    ProjectReleaseVersionHistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit);
}
