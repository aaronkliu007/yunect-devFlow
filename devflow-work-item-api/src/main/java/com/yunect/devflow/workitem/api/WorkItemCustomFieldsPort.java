package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;

/** Project-scoped optional fields and per-item values. */
public interface WorkItemCustomFieldsPort {
    enum Kind { TEXT, NUMBER, DATE, BOOLEAN }
    record Field(UUID id,String name,Kind type,boolean enabled,long revision) {}
    record Value(Field field,String value,long revision) {}
    record Event(long revision,String oldValue,String newValue,String actorIssuer,String actorSubject,java.time.Instant occurredAt) {}
    record HistoryPage(List<Event> items,Long nextBefore) { public HistoryPage { items=List.copyOf(items); } }
    record FieldChange(long revision,String name,boolean enabled,String actorIssuer,String actorSubject,java.time.Instant occurredAt) {}
    record FieldHistoryPage(List<FieldChange> items,Long nextBefore) { public FieldHistoryPage { items=List.copyOf(items); } }
    List<Field> fields(TrustedRequestContext actor,ProjectRef project);
    Field create(TrustedRequestContext actor,ProjectRef project,UUID id,String name,Kind type);
    Field configure(TrustedRequestContext actor,ProjectRef project,UUID id,long expectedRevision,String name,boolean enabled);
    FieldHistoryPage fieldHistory(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit);
    List<Value> values(TrustedRequestContext actor,ProjectRef project,WorkItemId item);
    HistoryPage history(TrustedRequestContext actor,ProjectRef project,WorkItemId item,UUID field,Long before,int limit);
    Value setValue(TrustedRequestContext actor,ProjectRef project,WorkItemId item,UUID field,long expectedRevision,long fieldRevision,UUID requestId,String value);
}
