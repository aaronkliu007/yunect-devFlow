package com.yunect.devflow.design.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.*;
public interface DesignArtifactSearchPort {
 record Hit(UUID id,long version,UUID requirementId,long requirementVersion,String title) {}
 record Page(List<Hit> items,UUID nextCursor) { public Page { items=List.copyOf(items); } }
 Page searchArtifacts(TrustedRequestContext actor,ProjectRef project,UUID after,int limit,String keyword);
}
