package com.yunect.devflow.project.api;

import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface ProjectMilestoneService extends ProjectMilestoneReadPort {
    record Page(List<ProjectMilestone> items,LocalDate nextDate,UUID nextId){public Page{items=List.copyOf(items);}}
    List<ProjectMilestone> list(TrustedRequestContext actor,ProjectRef project);
    Page page(TrustedRequestContext actor,ProjectRef project,LocalDate afterDate,UUID afterId,int limit,String filter,LocalDate asOf,String keyword);
    default Page page(TrustedRequestContext a,ProjectRef p,LocalDate date,UUID id,int limit){return page(a,p,date,id,limit,"all",null,"");}
    default Page page(TrustedRequestContext a,ProjectRef p,LocalDate date,UUID id,int limit,String filter,LocalDate asOf){return page(a,p,date,id,limit,filter,asOf,"");}
    ProjectMilestone create(TrustedRequestContext actor,ProjectRef project,UUID id,String name,LocalDate date);
    ProjectMilestone update(TrustedRequestContext actor,ProjectRef project,UUID id,UUID request,long expected,String name,LocalDate date,String status);
    ProjectMilestoneHistory history(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit);
}
