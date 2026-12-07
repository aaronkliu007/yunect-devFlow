package com.yunect.devflow.code.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** The caller authorizes the project and the referenced business object before querying. */
public interface BusinessCodeLinksPort {
 record Link(UUID id,UUID eventId,String revision,String commitUrl,String repositoryUrl,LocalDateTime createdAt,LocalDateTime revokedAt,String revokeReason,String revokeSubject){}
 record Page(List<Link> items,UUID nextCursor){public Page{items=List.copyOf(items);}}
 record ProjectLink(String type,UUID objectId,Link link){}
 record ProjectPage(List<ProjectLink> items,UUID nextCursor){public ProjectPage{items=List.copyOf(items);}}
 Link activeLink(TrustedRequestContext actor,ProjectRef project,String type,UUID objectId,UUID linkId);
 Page list(TrustedRequestContext actor,ProjectRef project,String type,UUID objectId,UUID after,int limit);
 ProjectPage projectPage(TrustedRequestContext actor,ProjectRef project,UUID after,int limit);
 void revoke(TrustedRequestContext actor,ProjectRef project,String type,UUID objectId,UUID linkId,UUID requestId,String reason,Runnable authorize);
}
