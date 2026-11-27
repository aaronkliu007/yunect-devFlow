package com.yunect.devflow.app;

import com.yunect.devflow.attachment.internal.WorkItemAttachmentService;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.*;
import java.io.ByteArrayInputStream;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WorkItemAttachmentControllerTest {
 @Test void uploadsAgainstTheScopedWorkItemAndForwardsTheAuthenticatedContext(){
  var contexts=mock(ProjectContextFactory.class);var files=mock(WorkItemAttachmentService.class);var auth=mock(JwtAuthenticationToken.class);var tenant=new TenantId("tenant");var project=new ProjectRef(tenant,"project");var actor=new TrustedRequestContext(new SubjectRef("iss","alice",true),tenant,"r");when(contexts.forProject(auth,project)).thenReturn(actor);var id=UUID.randomUUID();var item=UUID.randomUUID();when(files.upload(eq(actor),eq(project),eq(id),eq(item),any())).thenReturn(id);
  var controller=new WorkItemAttachmentController(contexts,files);controller.upload(auth,"tenant","project",id,item,new MockMultipartFile("file","a.txt","text/plain",new byte[]{65}));verify(files).upload(eq(actor),eq(project),eq(id),eq(item),argThat(f->f.length()==1 && f.originalFilename().equals("a.txt")));
 }
 @Test void downloadIsAnUncachedAttachmentRatherThanInlineContent(){
  var contexts=mock(ProjectContextFactory.class);var files=mock(WorkItemAttachmentService.class);var auth=mock(JwtAuthenticationToken.class);var tenant=new TenantId("tenant");var project=new ProjectRef(tenant,"project");var actor=new TrustedRequestContext(new SubjectRef("iss","alice",true),tenant,"r");when(contexts.forProject(auth,project)).thenReturn(actor);var id=UUID.randomUUID();when(files.open(actor,project,id)).thenReturn(new WorkItemAttachmentService.Download("a.txt","text/plain",1,new ByteArrayInputStream(new byte[]{65})));
  var response=new WorkItemAttachmentController(contexts,files).download(auth,"tenant","project",id);assertEquals("application/octet-stream",response.getHeaders().getContentType().toString());assertTrue(response.getHeaders().getFirst("Content-Disposition").startsWith("attachment"));assertEquals("no-store",response.getHeaders().getFirst("Cache-Control"));assertEquals("nosniff",response.getHeaders().getFirst("X-Content-Type-Options"));
 }
}
