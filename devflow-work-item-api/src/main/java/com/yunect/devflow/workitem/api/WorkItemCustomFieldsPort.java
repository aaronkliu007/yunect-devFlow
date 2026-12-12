package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Project-scoped optional fields and per-item values. */
public interface WorkItemCustomFieldsPort {
    enum Kind { TEXT, NUMBER, DATE, BOOLEAN, SELECT }
    record Field(UUID id,String name,Kind type,boolean enabled,long revision,List<String> options) {
        public Field { options=List.copyOf(options); }
        public Field(UUID id,String name,Kind type,boolean enabled,long revision){this(id,name,type,enabled,revision,List.of());}
    }
    record Value(Field field,String value,long revision) {}
    record Event(long revision,String oldValue,String newValue,String actorIssuer,String actorSubject,java.time.Instant occurredAt) {}
    record HistoryPage(List<Event> items,Long nextBefore) { public HistoryPage { items=List.copyOf(items); } }
    record FieldChange(long revision,String name,boolean enabled,String actorIssuer,String actorSubject,java.time.Instant occurredAt,List<String> options) { public FieldChange { options=List.copyOf(options); } }
    record FieldHistoryPage(List<FieldChange> items,Long nextBefore) { public FieldHistoryPage { items=List.copyOf(items); } }
    List<Field> fields(TrustedRequestContext actor,ProjectRef project);
    Field create(TrustedRequestContext actor,ProjectRef project,UUID id,String name,Kind type,List<String> options);
    default Field create(TrustedRequestContext actor,ProjectRef project,UUID id,String name,Kind type){return create(actor,project,id,name,type,List.of());}
    Field configure(TrustedRequestContext actor,ProjectRef project,UUID id,long expectedRevision,String name,boolean enabled,List<String> options);
    default Field configure(TrustedRequestContext actor,ProjectRef project,UUID id,long expectedRevision,String name,boolean enabled){return configure(actor,project,id,expectedRevision,name,enabled,List.of());}
    FieldHistoryPage fieldHistory(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit);
    List<Value> values(TrustedRequestContext actor,ProjectRef project,WorkItemId item);
    Map<UUID,Map<UUID,String>> valuesForItems(TrustedRequestContext actor,ProjectRef project,List<UUID> items,List<UUID> fields);
    HistoryPage history(TrustedRequestContext actor,ProjectRef project,WorkItemId item,UUID field,Long before,int limit);
    Value setValue(TrustedRequestContext actor,ProjectRef project,WorkItemId item,UUID field,long expectedRevision,long fieldRevision,UUID requestId,String value);
}
