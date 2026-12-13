package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.test.api.RequirementTestCasePort;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReleaseRequirementEvidenceControllerTest {
 @Test void checksBothScopesBeforeAndAfterReadingEvidence(){
  var contexts=mock(ProjectContextFactory.class);var versions=mock(ProjectReleaseVersionReadPort.class);var requirements=mock(RequirementReadPort.class);var cases=mock(RequirementTestCasePort.class);var auth=mock(JwtAuthenticationToken.class);
  var project=new ProjectRef(new TenantId("t"),"p");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"r");var release=UUID.randomUUID();var requirement=UUID.randomUUID();
  when(contexts.forProject(auth,project)).thenReturn(actor);var controller=new ReleaseRequirementEvidenceController(contexts,versions,requirements,cases);
  when(versions.get(actor,project,release)).thenThrow(new IllegalArgumentException("missing"));
  assertThrows(IllegalArgumentException.class,()->controller.evidence(auth,"t","p",release,requirement,2));verify(cases,never()).releaseEvidence(any(),any(),any(),any(),anyLong());
  reset(versions);when(requirements.getVersion(actor,project,requirement,2)).thenReturn(null).thenThrow(new SecurityException("revoked"));
  when(cases.releaseEvidence(actor,project,release,requirement,2)).thenReturn(new RequirementTestCasePort.ReleaseEvidence(1,0,0,1,0,0,0,0));
  assertThrows(SecurityException.class,()->controller.evidence(auth,"t","p",release,requirement,2));verify(versions,times(2)).get(actor,project,release);verify(requirements,times(2)).getVersion(actor,project,requirement,2);
  reset(versions,requirements,cases);when(requirements.getVersion(actor,project,requirement,2)).thenReturn(null).thenThrow(new SecurityException("revoked"));
  when(cases.releaseEvidenceAssignments(actor,project,release,requirement,2,null,50)).thenReturn(new RequirementTestCasePort.EvidencePage(java.util.List.of(),null));
  assertThrows(SecurityException.class,()->controller.assignments(auth,"t","p",release,requirement,2,null,50));verify(versions,times(2)).get(actor,project,release);verify(requirements,times(2)).getVersion(actor,project,requirement,2);
 }
}
