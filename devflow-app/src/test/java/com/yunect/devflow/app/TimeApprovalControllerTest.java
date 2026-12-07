package com.yunect.devflow.app;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.time.internal.*;
import com.yunect.devflow.time.api.TimeApprovalLockedException;
import com.yunect.devflow.time.api.TimeApprovalPort;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class TimeApprovalControllerTest {
 @Test void exposesApprovalWithExplicitOwnerAndMapsLockedEntries() throws Exception {
  var contexts=mock(ProjectContextFactory.class);var service=mock(TimeApprovalPort.class);var tenant=new TenantId("t");var context=new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"r");when(contexts.forProject(any(),any())).thenReturn(context);
  var mvc=MockMvcBuilders.standaloneSetup(new TimeApprovalController(contexts,service)).setControllerAdvice(new WorkItemExceptionHandler()).build();String id=UUID.randomUUID().toString(),path="/api/v1/tenants/t/projects/p/time-entries/"+id+"/approval";when(service.get(eq(context),any(),eq(UUID.fromString(id)),eq("issuer"),eq("alice"))).thenReturn(new TimeApprovalPort.State("DRAFT",0,1));mvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("DRAFT"));
  when(service.transition(eq(context),any(),eq(UUID.fromString(id)),eq("issuer"),eq("alice"),eq(1L),eq(0L),any(),eq("SUBMIT"),eq(""))).thenThrow(new TimeApprovalLockedException());String body="{\"requestId\":\""+UUID.randomUUID()+"\",\"entryVersion\":1,\"expectedRevision\":0,\"action\":\"SUBMIT\",\"reason\":\"\"}";mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"SUBMIT\"}")).andExpect(status().isBadRequest());
 }
 @Test void approvalQueueUsesThePublicPort() throws Exception {
  var contexts=mock(ProjectContextFactory.class);var service=mock(TimeApprovalPort.class);var tenant=new TenantId("t");var context=new TrustedRequestContext(new SubjectRef("issuer","reviewer",true),tenant,"r");when(contexts.forProject(any(),any())).thenReturn(context);
  when(service.pending(eq(context),any(),isNull(),eq(50))).thenReturn(new TimeApprovalPort.PendingPage(java.util.List.of(),null));
  var mvc=MockMvcBuilders.standaloneSetup(new TimeApprovalQueueController(contexts,service)).setControllerAdvice(new WorkItemExceptionHandler()).build();
  mvc.perform(get("/api/v1/tenants/t/projects/p/time-approval-queue")).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
 }
}
