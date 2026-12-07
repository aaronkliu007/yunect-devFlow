package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class MsgFlowDiscussionControllerTest {
    @Test void openPublicationRequiresWriteScopeAndDelegatesToAuthorizedWorkflow() throws Exception {
        var sessions=mock(com.yunect.devflow.security.local.LocalSessionService.class);var keys=mock(com.yunect.devflow.security.local.LocalApiKeyService.class);
        var filter=new LocalSecurityConfiguration.LocalBearerFilter(sessions,keys);var account=UUID.randomUUID();var key=UUID.randomUUID();
        var request=new org.springframework.mock.web.MockHttpServletRequest("POST","/api/open/v1/tenants/team/projects/project/msgflow-discussions/publish");request.addHeader("X-API-Key","credential");var response=new org.springframework.mock.web.MockHttpServletResponse();var chain=mock(jakarta.servlet.FilterChain.class);
        when(keys.authenticate("credential")).thenReturn(Optional.of(new com.yunect.devflow.security.local.LocalApiKeyService.Identity(key,account,java.util.Set.of("work-items:read"))));
        filter.doFilter(request,response,chain);assertEquals(403,response.getStatus());verifyNoInteractions(chain);
        request=new org.springframework.mock.web.MockHttpServletRequest("POST","/api/open/v1/tenants/team/projects/project/msgflow-discussions/publish");request.addHeader("X-API-Key","credential");response=new org.springframework.mock.web.MockHttpServletResponse();
        when(keys.authenticate("credential")).thenReturn(Optional.of(new com.yunect.devflow.security.local.LocalApiKeyService.Identity(key,account,java.util.Set.of("work-items:write"))));
        try{filter.doFilter(request,response,chain);verify(chain).doFilter(request,response);}finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
        var workflow=mock(MsgFlowDiscussionController.class);var controller=new OpenMsgFlowDiscussionController(workflow);var actor=mock(JwtAuthenticationToken.class);
        var input=new MsgFlowDiscussionController.Existing(UUID.randomUUID(),"grant1-"+UUID.randomUUID(),UUID.randomUUID());var expected=org.springframework.http.ResponseEntity.noContent().<Void>build();
        when(workflow.publish(actor,"team","project",input)).thenReturn(expected);assertSame(expected,controller.publish(actor,"team","project",input));verify(workflow).publish(actor,"team","project",input);
    }
    @Test void openConfirmationRequiresWriteScopeAndValidKey() throws Exception {
        var sessions=mock(com.yunect.devflow.security.local.LocalSessionService.class);var keys=mock(com.yunect.devflow.security.local.LocalApiKeyService.class);
        var filter=new LocalSecurityConfiguration.LocalBearerFilter(sessions,keys);var account=UUID.randomUUID();var key=UUID.randomUUID();
        var request=new org.springframework.mock.web.MockHttpServletRequest("POST","/api/open/v1/tenants/team/projects/project/msgflow-discussions/confirm");
        request.addHeader("X-API-Key","credential");var response=new org.springframework.mock.web.MockHttpServletResponse();var chain=mock(jakarta.servlet.FilterChain.class);
        when(keys.authenticate("credential")).thenReturn(Optional.of(new com.yunect.devflow.security.local.LocalApiKeyService.Identity(key,account,java.util.Set.of("work-items:read"))));
        filter.doFilter(request,response,chain);assertEquals(403,response.getStatus());verifyNoInteractions(chain);
        request=new org.springframework.mock.web.MockHttpServletRequest("POST","/api/open/v1/tenants/team/projects/project/msgflow-discussions/confirm");request.addHeader("X-API-Key","credential");response=new org.springframework.mock.web.MockHttpServletResponse();
        when(keys.authenticate("credential")).thenReturn(Optional.of(new com.yunect.devflow.security.local.LocalApiKeyService.Identity(key,account,java.util.Set.of("work-items:write"))));
        try {filter.doFilter(request,response,chain);verify(chain).doFilter(request,response);} finally {org.springframework.security.core.context.SecurityContextHolder.clearContext();}
    }
    @Test void openApiConfirmationReusesTheAuthorizedDiscussionWorkflow() {
        var delegate=mock(MsgFlowDiscussionController.class);var controller=new OpenMsgFlowDiscussionController(delegate);
        var actor=mock(JwtAuthenticationToken.class);var grant=UUID.randomUUID();var item=UUID.randomUUID();
        var request=new MsgFlowDiscussionController.Confirm(grant,"grant1-"+UUID.randomUUID(),item,"整理任务",com.yunect.devflow.workitem.api.WorkItemType.TASK,"讨论摘要");
        var expected=org.springframework.http.ResponseEntity.ok(new MsgFlowDiscussionController.Confirmation(item,"CREATED_PENDING"));
        when(delegate.confirm(actor,"team","project",request)).thenReturn(expected);
        assertSame(expected,controller.confirm(actor,"team","project",request));
        verify(delegate).confirm(actor,"team","project",request);
    }
    @Test void publicationChecksProjectAccessAndDoesNotCreateAnotherItem() {
        var contexts=mock(ProjectContextFactory.class);var access=mock(ProjectAccessPort.class);var client=mock(MsgFlowDiscussionClient.class);
        var commands=mock(com.yunect.devflow.workitem.api.IdempotentWorkItemCommandService.class);var queries=mock(com.yunect.devflow.workitem.api.WorkItemQueryService.class);var details=mock(com.yunect.devflow.workitem.api.WorkItemDetailsService.class);
        var controller=new MsgFlowDiscussionController(contexts,access,client,commands,queries,details);var auth=mock(JwtAuthenticationToken.class);var tenant=new TenantId("team");var project=new ProjectRef(tenant,"project");var actor=new TrustedRequestContext(new SubjectRef("https://devflow.local","bob",true),tenant,"req");when(contexts.forProject(auth,project)).thenReturn(actor);
        var grant=UUID.randomUUID();String secret="grant1-"+UUID.randomUUID();var id=UUID.randomUUID();var itemId=new com.yunect.devflow.workitem.api.WorkItemId(id);when(queries.get(actor,project,itemId)).thenReturn(new com.yunect.devflow.workitem.api.WorkItemView(itemId,project,"Existing"));when(client.publish(grant,secret,"team","project",id)).thenReturn(true);
        var input=new MsgFlowDiscussionController.Existing(grant,secret,id);doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(actor,project,ProjectAction.VIEW);assertEquals(org.springframework.http.HttpStatus.FORBIDDEN,controller.publish(auth,"team","project",input).getStatusCode());verify(client,never()).publish(any(),any(),any(),any(),any());
        doNothing().when(access).requireAccess(actor,project,ProjectAction.VIEW);assertEquals(org.springframework.http.HttpStatus.NO_CONTENT,controller.publish(auth,"team","project",input).getStatusCode());verify(commands,never()).create(any(),any(),any());
    }
    @Test void linksExistingWorkItemOnlyWithViewAndUpdatePermissions() {
        var contexts=mock(ProjectContextFactory.class);var access=mock(ProjectAccessPort.class);var client=mock(MsgFlowDiscussionClient.class);
        var commands=mock(com.yunect.devflow.workitem.api.IdempotentWorkItemCommandService.class);var queries=mock(com.yunect.devflow.workitem.api.WorkItemQueryService.class);
        var details=mock(com.yunect.devflow.workitem.api.WorkItemDetailsService.class);var controller=new MsgFlowDiscussionController(contexts,access,client,commands,queries,details);var auth=mock(JwtAuthenticationToken.class);
        var tenant=new TenantId("team");var project=new ProjectRef(tenant,"project");var actor=new TrustedRequestContext(new SubjectRef("https://devflow.local","bob",true),tenant,"req");when(contexts.forProject(auth,project)).thenReturn(actor);
        var grant=UUID.randomUUID();String secret="grant1-"+UUID.randomUUID();var id=UUID.randomUUID();var itemId=new com.yunect.devflow.workitem.api.WorkItemId(id);
        when(queries.get(actor,project,itemId)).thenReturn(new com.yunect.devflow.workitem.api.WorkItemView(itemId,project,"Existing"));
        when(client.read(grant,secret)).thenReturn(Optional.of(new MsgFlowDiscussionClient.Draft(new MsgFlowDiscussionClient.Source("room",List.of("m1")),List.of("hello"),"hello")));
        when(client.complete(grant,secret,"team","project",id)).thenReturn(true);
        var input=new MsgFlowDiscussionController.Existing(grant,secret,id);
        doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);
        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN,controller.linkExisting(auth,"team","project",input).getStatusCode());verify(client,never()).complete(any(),any(),any(),any(),any());
        doNothing().when(access).requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);
        assertEquals("LINKED",controller.linkExisting(auth,"team","project",input).getBody().state());
        when(client.complete(grant,secret,"team","project",id)).thenThrow(new com.yunect.devflow.workitem.api.WorkItemOperationConflictException());
        assertEquals(org.springframework.http.HttpStatus.CONFLICT,controller.linkExisting(auth,"team","project",input).getStatusCode());
        verify(commands,never()).create(any(),any(),any());
    }
    @Test void onlyCurrentProjectCreatorCanReadExplicitlyGrantedDiscussion() throws Exception {
        var contexts=mock(ProjectContextFactory.class);var access=mock(ProjectAccessPort.class);var client=mock(MsgFlowDiscussionClient.class);
        var commands=mock(com.yunect.devflow.workitem.api.IdempotentWorkItemCommandService.class);var queries=mock(com.yunect.devflow.workitem.api.WorkItemQueryService.class);
        var details=mock(com.yunect.devflow.workitem.api.WorkItemDetailsService.class);var controller=new MsgFlowDiscussionController(contexts,access,client,commands,queries,details);var mvc=MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new WorkItemExceptionHandler()).build();
        var auth=mock(JwtAuthenticationToken.class);var tenant=new TenantId("dev-tenant");var project=new ProjectRef(tenant,"project");
        var actor=new TrustedRequestContext(new SubjectRef("https://devflow.local","different-user",true),tenant,"request");
        when(contexts.forProject(same(auth),eq(project))).thenReturn(actor);
        var id=UUID.randomUUID();var secret="grant1-"+UUID.randomUUID();var draft=new MsgFlowDiscussionClient.Draft(new MsgFlowDiscussionClient.Source("room",List.of("m1")),List.of("hello"),"hello");
        when(client.read(id,secret)).thenReturn(Optional.of(draft));String path="/api/v1/tenants/dev-tenant/projects/project/msgflow-discussions/preview";
        String body="{\"id\":\""+id+"\",\"secret\":\""+secret+"\"}";
        mvc.perform(post(path).principal(auth).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.editableText").value("hello"));
        verify(access,atLeastOnce()).requireAccess(actor,project,ProjectAction.VIEW);verify(access,atLeastOnce()).requireAccess(actor,project,ProjectAction.CREATE_WORK_ITEM);
        doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(actor,project,ProjectAction.CREATE_WORK_ITEM);
        mvc.perform(post(path).principal(auth).contentType("application/json").content(body)).andExpect(status().isForbidden());verify(client,times(1)).read(id,secret);
    }
    @Test void createsWorkItemAndRecoversSourceOnlyWithProjectPermission() {
        var contexts=mock(ProjectContextFactory.class);var access=mock(ProjectAccessPort.class);var client=mock(MsgFlowDiscussionClient.class);
        var commands=mock(com.yunect.devflow.workitem.api.IdempotentWorkItemCommandService.class);var queries=mock(com.yunect.devflow.workitem.api.WorkItemQueryService.class);
        var details=mock(com.yunect.devflow.workitem.api.WorkItemDetailsService.class);var controller=new MsgFlowDiscussionController(contexts,access,client,commands,queries,details);var auth=mock(JwtAuthenticationToken.class);
        var tenant=new TenantId("dev-tenant");var project=new ProjectRef(tenant,"project");var actor=new TrustedRequestContext(new SubjectRef("https://devflow.local","bob",true),tenant,"req");when(contexts.forProject(auth,project)).thenReturn(actor);
        var grant=UUID.randomUUID();String secret="grant1-"+UUID.randomUUID();var id=UUID.randomUUID();var itemId=new com.yunect.devflow.workitem.api.WorkItemId(id);
        var source=new MsgFlowDiscussionClient.Source("room",List.of("m1"));var draft=new MsgFlowDiscussionClient.Draft(source,List.of("hello"),"hello");
        when(client.read(grant,secret)).thenReturn(Optional.of(draft));
        var item=new com.yunect.devflow.workitem.api.WorkItemView(itemId,project,"处理事项");
        when(commands.create(eq(actor),eq(itemId),any())).thenReturn(item);when(queries.get(actor,project,itemId)).thenReturn(item);
        when(client.complete(grant,secret,"dev-tenant","project",id)).thenReturn(true);when(client.source("dev-tenant","project",id)).thenReturn(Optional.of(source));
        var desired=new com.yunect.devflow.workitem.api.WorkItemDetails("整理后的内容","","","");
        when(details.details(actor,project,itemId)).thenReturn(new com.yunect.devflow.workitem.api.WorkItemDetailsView(1,com.yunect.devflow.workitem.api.WorkItemDetails.empty()),new com.yunect.devflow.workitem.api.WorkItemDetailsView(2,desired));
        var input=new MsgFlowDiscussionController.Confirm(grant,secret,id,"处理事项",com.yunect.devflow.workitem.api.WorkItemType.TASK,"整理后的内容");
        doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);
        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN,controller.confirm(auth,"dev-tenant","project",input).getStatusCode());
        verify(commands,never()).create(any(),any(),any());
        doNothing().when(access).requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);
        assertEquals("LINKED",controller.confirm(auth,"dev-tenant","project",input).getBody().state());
        assertEquals("LINKED",controller.confirm(auth,"dev-tenant","project",input).getBody().state());
        verify(details,times(1)).updateDetails(actor,project,itemId,1,desired);
        assertEquals(source,controller.source(auth,"dev-tenant","project",id).getBody());
        doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(actor,project,ProjectAction.VIEW);
        org.junit.jupiter.api.Assertions.assertEquals(org.springframework.http.HttpStatus.FORBIDDEN,controller.source(auth,"dev-tenant","project",id).getStatusCode());
        verify(client,times(1)).source("dev-tenant","project",id);
    }
}
