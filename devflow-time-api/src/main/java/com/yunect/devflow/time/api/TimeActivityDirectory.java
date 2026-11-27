package com.yunect.devflow.time.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;

/** Project-owned work types. Names are immutable so historical records keep their original meaning. */
public interface TimeActivityDirectory {
    record Activity(UUID id, String name, boolean active, long version) {}
    record Policy(boolean strict, long version) {}
    record HistoryEntry(long id,String action,String typeName,String actorIssuer,String actorSubject,java.time.Instant changedAt) {}
    record HistoryPage(List<HistoryEntry> items,Long nextBefore) { public HistoryPage { items=List.copyOf(items); } }
    List<Activity> list(TrustedRequestContext actor, ProjectRef project);
    Activity create(TrustedRequestContext actor, ProjectRef project, UUID id, String name);
    Activity setActive(TrustedRequestContext actor, ProjectRef project, UUID id, long expectedVersion, boolean active);
    Policy policy(TrustedRequestContext actor, ProjectRef project);
    Policy setStrict(TrustedRequestContext actor, ProjectRef project, long expectedVersion, boolean strict);
    HistoryPage history(TrustedRequestContext actor, ProjectRef project, Long before, int limit);
}
