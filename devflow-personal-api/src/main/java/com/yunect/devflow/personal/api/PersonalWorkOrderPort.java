package com.yunect.devflow.personal.api;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.*;
public interface PersonalWorkOrderPort {
 record WorkKey(String tenant,String project,UUID id) {}
 record Order(long revision,List<WorkKey> items) { public Order { items=List.copyOf(items); } }
 Order get(SubjectRef subject);
 Optional<Long> replay(SubjectRef subject,long expectedRevision,UUID requestId,List<WorkKey> items);
 long save(SubjectRef subject,long expectedRevision,UUID requestId,List<WorkKey> items);
}
