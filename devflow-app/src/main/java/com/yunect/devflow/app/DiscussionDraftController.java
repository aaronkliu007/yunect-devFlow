package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/discussion-drafts")
@ConditionalOnProperty(prefix="devflow.discussion-draft",name="enabled",havingValue="true")
final class DiscussionDraftController {
    private final DraftLiveVerifier verifier;
    private final ProjectContextFactory contexts;
    private final DiscussionDrafts drafts;
    private final DiscussionDraftCompletion completion;
    DiscussionDraftController(DraftLiveVerifier verifier,ProjectContextFactory contexts,DiscussionDrafts drafts,DiscussionDraftCompletion completion){this.verifier=Objects.requireNonNull(verifier);this.contexts=Objects.requireNonNull(contexts);this.drafts=Objects.requireNonNull(drafts);this.completion=Objects.requireNonNull(completion);}
    record Input(String text,String conversationId,List<String> messageIds) { }
    record Confirmation(String title,WorkItemType type,String description) { }
    record Confirmed(UUID workItemId) { }
    record Completion(UUID workItemId,String conversationId,List<String> messageIds) { }
    @PutMapping("/{id}") ResponseEntity<Void> put(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody Input input) {
        try {
            var checked=verifier.verify(auth,tenantId);var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(checked,project);
            if(input==null||input.messageIds()==null||input.messageIds().stream().anyMatch(Objects::isNull))throw new IllegalArgumentException("Draft required");
            drafts.put(actor,checked.getToken().getClaimAsString("sid"),new DiscussionDrafts.Input(id,project,input.text(),input.conversationId(),input.messageIds()));
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        } catch(BadJwtException invalid){return failure(HttpStatus.UNAUTHORIZED);}
        catch(JwtException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
        catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){return failure(HttpStatus.FORBIDDEN);}
        catch(WorkItemOperationConflictException conflict){return failure(HttpStatus.CONFLICT);}
        catch(IllegalArgumentException invalid){return failure(HttpStatus.BAD_REQUEST);}
        catch(RuntimeException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
    }
    @GetMapping("/{id}") ResponseEntity<DiscussionDrafts.Draft> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id) {
        try {
            var checked=verifier.verify(auth,tenantId);var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(checked,project);
            return drafts.find(actor,checked.getToken().getClaimAsString("sid"),project,id)
                .map(draft->ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(draft))
                .orElseGet(()->failure(HttpStatus.NOT_FOUND));
        } catch(BadJwtException invalid){return failure(HttpStatus.UNAUTHORIZED);}
        catch(JwtException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
        catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){return failure(HttpStatus.FORBIDDEN);}
        catch(IllegalArgumentException invalid){return failure(HttpStatus.BAD_REQUEST);}
        catch(RuntimeException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
    }
    @PostMapping("/{id}/confirm") ResponseEntity<Confirmed> confirm(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody Confirmation input) {
        try {
            var checked=verifier.verify(auth,tenantId);var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(checked,project);
            if(input==null||input.type()==null)throw new IllegalArgumentException("Invalid confirmation");
            var result=completion.confirm(actor,checked.getToken().getClaimAsString("sid"),project,id,input.title(),input.type(),input.description());
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Confirmed(result.value()));
        } catch(BadJwtException invalid){return failure(HttpStatus.UNAUTHORIZED);}
        catch(JwtException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
        catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){return failure(HttpStatus.FORBIDDEN);}
        catch(WorkItemOperationConflictException conflict){return failure(HttpStatus.CONFLICT);}
        catch(IllegalArgumentException invalid){return failure(HttpStatus.BAD_REQUEST);}
        catch(RuntimeException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
    }
    @GetMapping("/{id}/completion") ResponseEntity<Completion> completion(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id) {
        try {
            var checked=verifier.verify(auth,tenantId);var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(checked,project);
            var result=completion.recover(actor,project,id);if(result.isEmpty())return failure(HttpStatus.NOT_FOUND);
            var receipt=result.get();
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Completion(receipt.workItemId().value(),receipt.conversationId(),receipt.messageIds()));
        } catch(BadJwtException invalid){return failure(HttpStatus.UNAUTHORIZED);}
        catch(JwtException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
        catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){return failure(HttpStatus.FORBIDDEN);}
        catch(IllegalArgumentException invalid){return failure(HttpStatus.BAD_REQUEST);}
        catch(RuntimeException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
    }
    private static <T> ResponseEntity<T> failure(HttpStatus status){return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).build();}
}
