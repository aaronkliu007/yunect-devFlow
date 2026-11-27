package com.yunect.devflow.capacity.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.*;
import java.util.*;
public interface ProjectCapacitySnapshotAttemptsPort {
 record Attempt(UUID id,Instant attemptedAt,String outcome,String reasonCode,UUID snapshotId,String actorIssuer,String actorSubject){}
 record Page(List<Attempt> items,boolean incomplete){public Page{items=List.copyOf(items);}}
 Page list(TrustedRequestContext actor,ProjectRef project,LocalDate date);
}
