package com.yunect.devflow.app;

import com.yunect.devflow.baseline.api.BaselineAdjustmentLookupPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.security.api.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BaselineTraceControllerTest {
 @Test void resolvesOnlyAnAdjustmentInTheAuthorizedProject(){
  var contexts=mock(ProjectContextFactory.class);var baselines=mock(BaselineAdjustmentLookupPort.class);var changes=mock(RequirementChangeReadPort.class);var requirements=mock(RequirementReadPort.class);var auth=mock(JwtAuthenticationToken.class);var project=new ProjectRef(new TenantId("t"),"p");var context=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var changeId=UUID.randomUUID();var requirementId=UUID.randomUUID();when(contexts.forProject(auth,project)).thenReturn(context);
  var controller=new BaselineTraceController(contexts,baselines,changes,requirements);
  assertThrows(IllegalArgumentException.class,()->controller.requirement(auth,"t","p",changeId));verifyNoInteractions(changes,requirements);
  when(baselines.containsAdjustment(context,project,changeId)).thenReturn(true);var change=mock(RequirementChange.class);when(change.requirementId()).thenReturn(requirementId);when(change.requirementVersion()).thenReturn(2L);when(changes.get(context,project,changeId)).thenReturn(change);var requirement=mock(RequirementVersion.class);when(requirement.id()).thenReturn(requirementId);when(requirement.version()).thenReturn(2L);when(requirement.title()).thenReturn("支付需求");when(requirements.getVersion(context,project,requirementId,2L)).thenReturn(requirement);
  assertNotNull(controller.requirement(auth,"t","p",changeId));verify(requirements).getVersion(context,project,requirementId,2L);verify(requirements,never()).getCurrent(any(),any(),any());
 }
}
