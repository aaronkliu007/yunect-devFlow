package com.yunect.devflow.personal.api;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.*;
public interface WorkbenchPreferencesPort {
 WorkbenchPreferences get(SubjectRef subject);
 WorkbenchPreferences save(SubjectRef subject,long expectedRevision,UUID requestId,String preset,List<String> order,Set<String> hidden);
}
