package com.yunect.devflow.design.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.*;
public interface DesignArtifactSearchPort {
 record Hit(UUID id,long version,UUID requirementId,long requirementVersion,String title,Long publicNumber) { public Hit(UUID id,long version,UUID requirementId,long requirementVersion,String title){this(id,version,requirementId,requirementVersion,title,null);} }
 record Page(List<Hit> items,UUID nextCursor) { public Page { items=List.copyOf(items); } }
 default long publicNumber(TrustedRequestContext actor,ProjectRef project,UUID id){throw new UnsupportedOperationException("design number unavailable");}
 default UUID findByPublicNumber(TrustedRequestContext actor,ProjectRef project,long number){throw new UnsupportedOperationException("design number lookup unavailable");}
 default Map<UUID,Long> publicNumbers(TrustedRequestContext actor,ProjectRef project,List<UUID> ids){throw new UnsupportedOperationException("design numbers unavailable");}
 default Hit findCurrent(TrustedRequestContext actor,ProjectRef project,UUID id){throw new UnsupportedOperationException("design lookup unavailable");}
 Page searchArtifacts(TrustedRequestContext actor,ProjectRef project,UUID after,int limit,String keyword);
}
