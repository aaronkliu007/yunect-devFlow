package com.yunect.devflow.test.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.*;
public interface TestCaseSearchPort {
 record Hit(UUID id,long version,String title) {}
 record Page(List<Hit> items,UUID nextCursor) { public Page { items=List.copyOf(items); } }
 default Hit findCurrent(TrustedRequestContext actor,ProjectRef project,UUID id){throw new UnsupportedOperationException("test case lookup unavailable");}
 Page searchCases(TrustedRequestContext actor,ProjectRef project,UUID after,int limit,String keyword);
 default long publicNumber(TrustedRequestContext actor,ProjectRef project,UUID id){throw new UnsupportedOperationException("test case number unavailable");}
 default Map<UUID,Long> publicNumbers(TrustedRequestContext actor,ProjectRef project,List<UUID> ids){throw new UnsupportedOperationException("test case numbers unavailable");}
 default UUID findByPublicNumber(TrustedRequestContext actor,ProjectRef project,long number){throw new UnsupportedOperationException("test case number unavailable");}
}
