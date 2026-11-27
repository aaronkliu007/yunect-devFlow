package com.yunect.devflow.code.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDateTime;
import java.util.*;
public interface ProjectRepositoryPort {
 record Repository(UUID id,String name,String url,String creatorIssuer,String creatorSubject,LocalDateTime createdAt,String archiveIssuer,String archiveSubject,LocalDateTime archivedAt){}
 record Page(List<Repository> items,boolean incomplete){public Page{items=List.copyOf(items);}}
 record SearchPage(List<Repository> items,UUID nextCursor){public SearchPage{items=List.copyOf(items);}}
 Page list(TrustedRequestContext actor,ProjectRef project);
 SearchPage page(TrustedRequestContext actor,ProjectRef project,UUID after,int limit,String keyword);
 SearchPage history(TrustedRequestContext actor,ProjectRef project,UUID after,int limit,String keyword);
 Repository add(TrustedRequestContext actor,ProjectRef project,UUID id,String name,String url);
 Repository archive(TrustedRequestContext actor,ProjectRef project,UUID id,UUID requestId);
}
