package com.yunect.devflow.code.api;
import java.time.LocalDateTime;
import java.util.*;
public interface CodeReferencePort {
 record Reference(UUID id,UUID workItemId,String repository,String revision,String commitUrl,String creatorIssuer,String creatorSubject,LocalDateTime createdAt,String revokeIssuer,String revokeSubject,String revokeReason,LocalDateTime revokedAt,String source,UUID sourceEventId) {}
 record Page(List<Reference> items,UUID nextCursor){public Page{items=List.copyOf(items);}}
 record ProjectPage(List<Reference> items,UUID nextCursor,boolean incomplete){public ProjectPage{items=List.copyOf(items);}}
}
