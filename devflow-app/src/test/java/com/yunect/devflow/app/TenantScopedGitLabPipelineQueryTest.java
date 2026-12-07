package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantScopedGitLabPipelineQueryTest {
 @Test void rejectsCrossTenantBeforeAnyCodeStoreAccess(){
  var a=new TenantId("a");var actor=new TrustedRequestContext(new SubjectRef("iss","alice",true),a,"r");var source=mock(DataSource.class);
  var query=new TenantScopedGitLabPipelineQuery(new TenantModuleDataSources(Map.of(new TenantModuleDataSources.Key(a,"code-reference"),source)),mock(ProjectAccessPort.class));
  assertThrows(TenantAccessDeniedException.class,()->query.list(actor,new ProjectRef(new TenantId("b"),"p"),UUID.randomUUID(),"a".repeat(40)));
  verifyNoInteractions(source);
 }
}
