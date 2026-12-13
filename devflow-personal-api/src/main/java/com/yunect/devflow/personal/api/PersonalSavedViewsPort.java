package com.yunect.devflow.personal.api;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.*;
public interface PersonalSavedViewsPort {
 record Filters(String status,String tenant,String project,String type,String priority,String deadline,String sort,String keyword,UUID iterationId,String acknowledgement,String dependency,Boolean descendants,String severity) {
  public Filters { if ("all".equals(acknowledgement)) acknowledgement=null; if ("all".equals(dependency)) dependency=null; if (Boolean.FALSE.equals(descendants)) descendants=null; if ("ALL".equals(severity)) severity=null; }
  public Filters(String status,String tenant,String project,String type,String priority,String deadline,String sort,String keyword,UUID iterationId,String acknowledgement,String dependency,Boolean descendants){this(status,tenant,project,type,priority,deadline,sort,keyword,iterationId,acknowledgement,dependency,descendants,null);}
  public Filters(String status,String tenant,String project,String type,String priority,String deadline,String sort,String keyword,UUID iterationId,String acknowledgement,String dependency){this(status,tenant,project,type,priority,deadline,sort,keyword,iterationId,acknowledgement,dependency,null);}
  public Filters(String status,String tenant,String project,String type,String priority,String deadline,String sort,String keyword,UUID iterationId,String acknowledgement){this(status,tenant,project,type,priority,deadline,sort,keyword,iterationId,acknowledgement,null);}
  public Filters(String status,String tenant,String project,String type,String priority,String deadline,String sort,String keyword,UUID iterationId){this(status,tenant,project,type,priority,deadline,sort,keyword,iterationId,null);}
  public Filters(String status,String tenant,String project,String type,String priority,String deadline,String sort,String keyword){this(status,tenant,project,type,priority,deadline,sort,keyword,null,null);}
 }
 record View(UUID id,String name,Filters filters) {}
 record Snapshot(long revision,List<View> items) { public Snapshot { items=List.copyOf(items); } }
 Snapshot list(SubjectRef actor);
 long put(SubjectRef actor,long expectedRevision,UUID requestId,View view);
 long delete(SubjectRef actor,long expectedRevision,UUID requestId,UUID id);
}
