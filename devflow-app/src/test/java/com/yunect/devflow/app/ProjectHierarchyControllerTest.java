package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProjectHierarchyControllerTest {
 @Test void mapsRequestsToTheScopedHierarchyPort(){
  var contexts=mock(ProjectContextFactory.class);var hierarchy=mock(ProjectHierarchyPort.class);var auth=mock(JwtAuthenticationToken.class);var tenant=new TenantId("t");var child=new ProjectRef(tenant,"child");var parent=new ProjectRef(tenant,"parent");var context=new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"r");when(contexts.forProject(auth,child)).thenReturn(context);var controller=new ProjectHierarchyController(contexts,hierarchy);var request=UUID.randomUUID();
  controller.parent(auth,"t","child");verify(hierarchy).parent(context,child);
  controller.children(auth,"t","child","cursor",20);verify(hierarchy).children(context,child,"cursor",20);
  controller.update(auth,"t","child",new ProjectHierarchyController.UpdateInput("parent",0L,request));verify(hierarchy).setParent(context,child,parent,0,request);
  controller.update(auth,"t","child",new ProjectHierarchyController.UpdateInput(null,1L,request));verify(hierarchy).setParent(context,child,null,1,request);
  assertThrows(IllegalArgumentException.class,()->controller.update(auth,"t","child",new ProjectHierarchyController.UpdateInput(null,null,request)));
 }
}
