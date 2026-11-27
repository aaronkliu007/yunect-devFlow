package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementService;
import com.yunect.devflow.security.api.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class RequirementCurrentControllerTest {
 @Test void currentUsesTheProjectScopedAuthorizationService(){var contexts=mock(ProjectContextFactory.class);var service=mock(RequirementService.class);var auth=mock(JwtAuthenticationToken.class);var project=new ProjectRef(new TenantId("t"),"p");var actor=new TrustedRequestContext(new SubjectRef("iss","alice",true),project.tenantId(),"r");var id=UUID.randomUUID();when(contexts.forProject(auth,project)).thenReturn(actor);when(service.getCurrent(actor,project,id)).thenReturn(new RequirementVersion(id,project,3,"需求","内容"));var controller=new RequirementController(contexts,service);controller.current(auth,"t","p",id);verify(service).getCurrent(actor,project,id);when(service.getCurrent(actor,project,id)).thenThrow(new ProjectAccessDeniedException("revoked"));assertThrows(ProjectAccessDeniedException.class,()->controller.current(auth,"t","p",id));}
}
