package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.security.api.TenantId;
import org.junit.jupiter.api.Test;
import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantScopedGitLabWebhookTest {
 @Test void unknownOrMissingTenantCannotFallBackToAnotherStore(){
  var source=mock(DataSource.class);var resolver=new TenantScopedGitLabWebhook(new TenantModuleDataSources(Map.of(new TenantModuleDataSources.Key(new TenantId("a"),"code-reference"),source)),mock(ProjectAccessPort.class));
  assertThrows(SecurityException.class,()->resolver.resolve(null,UUID.randomUUID(),"secret"));
  assertThrows(SecurityException.class,()->resolver.resolve("b",UUID.randomUUID(),"secret"));
  verifyNoInteractions(source);
 }
}
