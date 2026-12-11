package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.test.api.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReleaseTestPlanControllerTest {
 @Test void validatesReleaseBeforeWritingAndDoesNotLinkOnFailure() {
  var contexts=mock(ProjectContextFactory.class); var versions=mock(ProjectReleaseVersionReadPort.class); var tests=mock(TestManagementPort.class); var auth=mock(JwtAuthenticationToken.class);
  var project=new ProjectRef(new TenantId("t"),"p"); var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"r"); var version=UUID.randomUUID(); var plan=UUID.randomUUID();
  when(contexts.forProject(auth,project)).thenReturn(actor); var controller=new ReleaseTestPlanController(contexts,versions,tests);
  when(versions.get(actor,project,version)).thenThrow(new IllegalArgumentException("missing"));
  assertThrows(IllegalArgumentException.class,()->controller.link(auth,"t","p",version,plan)); verify(tests,never()).linkReleasePlan(any(),any(),any(),any());
  reset(versions); controller.link(auth,"t","p",version,plan); var order=inOrder(versions,tests); order.verify(versions).get(actor,project,version); order.verify(tests).linkReleasePlan(actor,project,version,plan);
 }
}
