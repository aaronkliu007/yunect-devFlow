package com.yunect.devflow.project.api;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDate;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
public interface ProjectIterationService {
 ProjectIteration create(TrustedRequestContext actor,ProjectRef project,UUID id,String name,LocalDate start,LocalDate end);
 ProjectIteration revise(TrustedRequestContext actor,ProjectRef project,UUID id,long expected,UUID request,String name,LocalDate start,LocalDate end);
 ProjectIteration transition(TrustedRequestContext actor,ProjectRef project,UUID id,long expected,UUID request,String target);
 ProjectIteration get(TrustedRequestContext actor,ProjectRef project,UUID id);
 Map<UUID,ProjectIteration> batch(TrustedRequestContext actor,ProjectRef project,List<UUID> ids);
 ProjectIterationPage list(TrustedRequestContext actor,ProjectRef project,UUID after,int limit);
 ProjectIterationHistory history(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit);
 /** Execute while the target iteration is locked against concurrent revision or status changes. */
 <T> T withLockedIteration(TrustedRequestContext actor,ProjectRef project,UUID id,Supplier<T> operation);
}
