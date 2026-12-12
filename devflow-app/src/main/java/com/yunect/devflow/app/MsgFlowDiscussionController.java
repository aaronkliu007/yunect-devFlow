package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.util.Objects;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

/** 用户在 DevFlow 的项目权限和 msgFlow 的讨论授权分别生效。 */
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/msgflow-discussions")
@ConditionalOnProperty(prefix="devflow.msgflow.open-api",name="enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(MsgFlowConfiguredCondition.class)
final class MsgFlowDiscussionController {
    private final ProjectContextFactory contexts;private final ProjectAccessPort access;private final MsgFlowDiscussionClient msgflow;private final IdempotentWorkItemCommandService commands;private final WorkItemQueryService queries;private final WorkItemDetailsService details;
    MsgFlowDiscussionController(ProjectContextFactory contexts,ProjectAccessPort access,MsgFlowDiscussionClient msgflow,IdempotentWorkItemCommandService commands,WorkItemQueryService queries,WorkItemDetailsService details){this.details=Objects.requireNonNull(details);this.contexts=Objects.requireNonNull(contexts);this.access=Objects.requireNonNull(access);this.msgflow=Objects.requireNonNull(msgflow);this.commands=Objects.requireNonNull(commands);this.queries=Objects.requireNonNull(queries);}
    record Input(UUID id,String secret,String mode){@Override public String toString(){return "Input[redacted]";}}
    @PostMapping("/preview") ResponseEntity<MsgFlowDiscussionClient.Draft> preview(JwtAuthenticationToken authentication,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Input input){
        try {
            if(authentication==null||input==null)throw new IllegalArgumentException("Invalid request");
            var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(authentication,project);authorizePreview(actor,project,input.mode());
            var draft=msgflow.read(input.id(),input.secret());authorizePreview(actor,project,input.mode());
            return draft.map(value->ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value)).orElseGet(()->failure(HttpStatus.NOT_FOUND));
        }catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){return failure(HttpStatus.FORBIDDEN);}
        catch(IllegalArgumentException invalid){return failure(HttpStatus.BAD_REQUEST);}
        catch(IllegalStateException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
    }
    record Confirm(UUID grantId,String secret,UUID workItemId,String title,WorkItemType type,String description) { @Override public String toString(){return "Confirm[redacted]";} }
    record Confirmation(UUID workItemId,String state) { }
    record Existing(UUID grantId,String secret,UUID workItemId) { @Override public String toString(){return "Existing[redacted]";} }
    @PostMapping("/link-existing") ResponseEntity<Confirmation> linkExisting(JwtAuthenticationToken authentication,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Existing input){
        try{
            if(authentication==null||input==null||input.workItemId()==null)throw new IllegalArgumentException("Invalid request");
            var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(authentication,project);authorizePreview(actor,project,"link");
            var id=new WorkItemId(input.workItemId());Objects.requireNonNull(queries.get(actor,project,id));
            if(msgflow.read(input.grantId(),input.secret()).isEmpty())return failure(HttpStatus.NOT_FOUND);
            authorizePreview(actor,project,"link");Objects.requireNonNull(queries.get(actor,project,id));
            boolean linked=msgflow.complete(input.grantId(),input.secret(),tenantId,projectId,input.workItemId());
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Confirmation(input.workItemId(),linked?"LINKED":"LINK_PENDING"));
        }catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){return failure(HttpStatus.FORBIDDEN);}
        catch(WorkItemOperationConflictException conflict){return failure(HttpStatus.CONFLICT);}
        catch(IllegalArgumentException invalid){return failure(HttpStatus.BAD_REQUEST);}
        catch(IllegalStateException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
    }
    @PostMapping("/confirm") ResponseEntity<Confirmation> confirm(JwtAuthenticationToken authentication,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Confirm input){
        try{
            if(authentication==null||input==null||input.workItemId()==null||input.title()==null||input.title().isBlank()||input.title().length()>255||input.description()==null||input.description().length()>16384||input.description().getBytes(java.nio.charset.StandardCharsets.UTF_8).length>65532||input.type()==null||!java.util.Set.of(WorkItemType.TASK,WorkItemType.DEFECT).contains(input.type()))throw new IllegalArgumentException("Invalid request");
            var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(authentication,project);authorize(actor,project);
            if(msgflow.read(input.grantId(),input.secret()).isEmpty())return failure(HttpStatus.NOT_FOUND);
            authorize(actor,project);access.requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);var id=new WorkItemId(input.workItemId());var item=commands.create(actor,id,new CreateWorkItemCommand(project,input.title(),input.type()));
            if(item==null||!id.equals(item.id())||!project.equals(item.project()))throw new IllegalStateException("Invalid work item receipt");
            access.requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);
            var wanted=new WorkItemDetails(input.description(),"","","");var existing=details.details(actor,project,id);
            if(!wanted.equals(existing.details())) {
                if(existing.version()!=1||!WorkItemDetails.empty().equals(existing.details()))return failure(HttpStatus.CONFLICT);
                details.updateDetails(actor,project,id,existing.version(),wanted);
            }
            authorize(actor,project);boolean linked;
            try{linked=msgflow.complete(input.grantId(),input.secret(),tenantId,projectId,input.workItemId());}catch(IllegalStateException unavailable){linked=false;}
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Confirmation(input.workItemId(),linked?"LINKED":"CREATED_PENDING"));
        }catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){return failure(HttpStatus.FORBIDDEN);}
        catch(WorkItemOperationConflictException conflict){return failure(HttpStatus.CONFLICT);}
        catch(IllegalArgumentException invalid){return failure(HttpStatus.BAD_REQUEST);}
        catch(IllegalStateException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
    }
    @PostMapping("/publish") ResponseEntity<Void> publish(JwtAuthenticationToken authentication,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Existing input){
        try{
            if(authentication==null||input==null||input.workItemId()==null)throw new IllegalArgumentException("Invalid request");
            var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(authentication,project);authorizePreview(actor,project,"link");
            Objects.requireNonNull(queries.get(actor,project,new WorkItemId(input.workItemId())));authorizePreview(actor,project,"link");
            return msgflow.publish(input.grantId(),input.secret(),tenantId,projectId,input.workItemId())?ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build():failure(HttpStatus.NOT_FOUND);
        }catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){return failure(HttpStatus.FORBIDDEN);}
        catch(IllegalArgumentException invalid){return failure(HttpStatus.BAD_REQUEST);}
        catch(IllegalStateException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
    }
    @GetMapping("/{workItemId}/source") ResponseEntity<MsgFlowDiscussionClient.Source> source(JwtAuthenticationToken authentication,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID workItemId){
        try{
            if(authentication==null||workItemId==null)throw new IllegalArgumentException("Invalid request");var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(authentication,project);
            access.requireAccess(actor,project,ProjectAction.VIEW);Objects.requireNonNull(queries.get(actor,project,new WorkItemId(workItemId)));access.requireAccess(actor,project,ProjectAction.VIEW);
            var source=msgflow.source(tenantId,projectId,workItemId);access.requireAccess(actor,project,ProjectAction.VIEW);
            return source.map(value->ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value)).orElseGet(()->failure(HttpStatus.NOT_FOUND));
        }catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){return failure(HttpStatus.FORBIDDEN);}
        catch(IllegalArgumentException invalid){return failure(HttpStatus.BAD_REQUEST);}
        catch(IllegalStateException unavailable){return failure(HttpStatus.SERVICE_UNAVAILABLE);}
    }
    private void authorize(TrustedRequestContext actor,ProjectRef project){access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.CREATE_WORK_ITEM);}
    private void authorizePreview(TrustedRequestContext actor,ProjectRef project,String mode){
        if(mode==null||mode.equals("create")){authorize(actor,project);return;}
        if(!mode.equals("link"))throw new IllegalArgumentException("invalid mode");
        access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);
    }
    private static <T> ResponseEntity<T> failure(HttpStatus status){return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).build();}
}
