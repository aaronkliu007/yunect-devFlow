package com.yunect.devflow.test.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.*;
public interface TestCaseSearchPort {
 record Hit(UUID id,long version,String title) {}
 record Page(List<Hit> items,UUID nextCursor) { public Page { items=List.copyOf(items); } }
 Page searchCases(TrustedRequestContext actor,ProjectRef project,UUID after,int limit,String keyword);
}
