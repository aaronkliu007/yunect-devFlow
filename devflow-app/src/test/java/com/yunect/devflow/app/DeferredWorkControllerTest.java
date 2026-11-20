package com.yunect.devflow.app;

import com.yunect.devflow.personal.api.DeferredWorkPort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.workitem.api.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeferredWorkControllerTest {
 @Test void onlyTheCurrentlyAssignedPersonMayMarkWork(){
  var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var items=mock(WorkItemQueryService.class);var deferred=mock(DeferredWorkPort.class);var auth=mock(JwtAuthenticationToken.class);var actor=new SubjectRef("issuer","alice",true);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(actor,tenant,"r");var id=new WorkItemId(UUID.randomUUID());when(identities.authenticatedSubject(auth)).thenReturn(actor);when(contexts.forProject(auth,project)).thenReturn(context);when(items.get(context,project,id)).thenReturn(new WorkItemView(id,project,"任务",WorkItemStatus.TODO,1,"issuer","bob"));var request=UUID.randomUUID();var controller=new DeferredWorkController(identities,contexts,items,deferred);
  assertThrows(ProjectAccessDeniedException.class,()->controller.set(auth,"t","p",id.value(),new DeferredWorkController.Input(true,request)));verifyNoInteractions(deferred);when(items.get(context,project,id)).thenReturn(new WorkItemView(id,project,"任务",WorkItemStatus.TODO,1,"issuer","alice"));controller.set(auth,"t","p",id.value(),new DeferredWorkController.Input(true,request));verify(deferred).set(actor,"t","p",id.value(),request,true);when(contexts.forProject(auth,project)).thenThrow(new ProjectAccessDeniedException("revoked"));assertThrows(ProjectAccessDeniedException.class,()->controller.set(auth,"t","p",id.value(),new DeferredWorkController.Input(false,request)));verify(deferred,never()).set(actor,"t","p",id.value(),request,false);
 }
}
