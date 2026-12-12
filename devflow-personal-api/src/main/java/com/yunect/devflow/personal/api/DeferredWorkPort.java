package com.yunect.devflow.personal.api;

import com.yunect.devflow.security.api.SubjectRef;
import java.util.*;
import java.time.LocalDate;

public interface DeferredWorkPort {
    Set<UUID> find(SubjectRef subject,String tenant,String project,List<UUID> ids);
    void set(SubjectRef subject,String tenant,String project,UUID id,UUID requestId,boolean deferred);
    void set(SubjectRef subject,String tenant,String project,UUID id,UUID requestId,boolean deferred,LocalDate resumeOn);
    record State(LocalDate resumeOn) {}
    Map<UUID,State> states(SubjectRef subject,String tenant,String project,List<UUID> ids);
}
