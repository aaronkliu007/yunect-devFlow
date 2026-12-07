package com.yunect.devflow.time.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Project time closing dates and their audit history. */
public interface TimePeriodLockPort {
    record State(LocalDate lockedThrough,long revision) { }
    record Event(UUID requestId,long revision,LocalDate previous,LocalDate current,String reason,String issuer,String subject,Instant changedAt) { }
    State get(TrustedRequestContext actor,ProjectRef project);
    State getForEntry(TrustedRequestContext actor,ProjectRef project);
    long update(TrustedRequestContext actor,ProjectRef project,long expected,UUID request,LocalDate date,String reason);
    List<Event> history(TrustedRequestContext actor,ProjectRef project,int limit);
}
