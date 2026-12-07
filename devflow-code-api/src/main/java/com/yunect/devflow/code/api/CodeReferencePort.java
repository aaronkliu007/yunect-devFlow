package com.yunect.devflow.code.api;
import java.time.LocalDateTime;
import java.util.*;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
public interface CodeReferencePort {
 record Reference(UUID id,UUID workItemId,String repository,String revision,String commitUrl,String creatorIssuer,String creatorSubject,LocalDateTime createdAt,String revokeIssuer,String revokeSubject,String revokeReason,LocalDateTime revokedAt,String source,UUID sourceEventId) {}
 record Page(List<Reference> items,UUID nextCursor){public Page{items=List.copyOf(items);}}
 record ProjectPage(List<Reference> items,UUID nextCursor,boolean incomplete){public ProjectPage{items=List.copyOf(items);}}
 Reference activeGitLabReference(TrustedRequestContext actor,ProjectRef project,UUID item,UUID id);
 Reference create(TrustedRequestContext actor,ProjectRef project,UUID item,UUID id,String repository,String revision,String commitUrl);
 Page page(TrustedRequestContext actor,ProjectRef project,UUID item,UUID after,int limit);
 ProjectPage projectPage(TrustedRequestContext actor,ProjectRef project,UUID after,int limit);
 Reference revoke(TrustedRequestContext actor,ProjectRef project,UUID item,UUID id,UUID request,String reason);
}
