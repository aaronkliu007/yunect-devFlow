package com.yunect.devflow.code.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Read access to pipeline observations; referenced-object access is rechecked. */
public interface GitLabPipelineQueryPort {
 record Event(UUID id,long pipelineId,String revision,String ref,String status,String url,LocalDateTime receivedAt) {}
 record Page(List<Event> items,boolean truncated){public Page{items=List.copyOf(items);}}
 Page list(TrustedRequestContext actor,ProjectRef project,UUID repository,String revision);
 Page forReference(TrustedRequestContext actor,ProjectRef project,UUID item,UUID reference,CodeReferencePort references);
 Page forBusinessReference(TrustedRequestContext actor,ProjectRef project,String type,UUID object,UUID link,BusinessCodeLinksPort links,Runnable authorize);
}
