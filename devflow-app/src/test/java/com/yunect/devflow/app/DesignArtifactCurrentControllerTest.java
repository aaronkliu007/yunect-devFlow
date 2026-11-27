package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.design.api.*;
import com.yunect.devflow.design.internal.DesignArtifactService;
import com.yunect.devflow.security.api.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class DesignArtifactCurrentControllerTest {
 @Test void currentUsesScopedAuthorizedService(){var contexts=mock(ProjectContextFactory.class);var service=mock(DesignArtifactService.class);var auth=mock(JwtAuthenticationToken.class);var project=new ProjectRef(new TenantId("t"),"p");var actor=new TrustedRequestContext(new SubjectRef("iss","alice",true),project.tenantId(),"r");var id=UUID.randomUUID();when(contexts.forProject(auth,project)).thenReturn(actor);when(service.findCurrent(actor,project,id)).thenReturn(new DesignArtifactSearchPort.Hit(id,3,UUID.randomUUID(),2,"成果"));var controller=new DesignArtifactController(contexts,service);controller.current(auth,"t","p",id);verify(service).findCurrent(actor,project,id);when(service.findCurrent(actor,project,id)).thenThrow(new ProjectAccessDeniedException("revoked"));assertThrows(ProjectAccessDeniedException.class,()->controller.current(auth,"t","p",id));}
}
