package com.yunect.devflow.capacity.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
public interface ProjectCapacityPlanPort {
 record Plan(String issuer,String subject,LocalDate date,long version,BigDecimal plannedHours,String note,String actorIssuer,String actorSubject,LocalDateTime recordedAt){}
 record Page(List<Plan> items,boolean incomplete){public Page{items=List.copyOf(items);}}
 Plan save(TrustedRequestContext actor,ProjectRef project,SubjectRef person,LocalDate date,UUID request,long expected,BigDecimal hours,String note);
 Page list(TrustedRequestContext actor,ProjectRef project,LocalDate date);
 Page history(TrustedRequestContext actor,ProjectRef project,SubjectRef person,LocalDate date);
 Plan mine(TrustedRequestContext actor,ProjectRef project,LocalDate date);
}
