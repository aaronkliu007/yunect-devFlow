package com.yunect.devflow.app;
import com.yunect.devflow.requirement.api.RequirementAcceptanceOwnerPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class RequirementAcceptanceContractTest {
 @Test void ownerEditingAndPersonalInboxSharePublicTenantRoutedContract() throws Exception {
  assertNotNull(RequirementAcceptanceOwnerPort.class.getMethod("get",TrustedRequestContext.class,ProjectRef.class,UUID.class));
  assertTrue(java.util.Arrays.asList(RequirementAcceptanceOwnerController.class.getConstructors()[0].getParameterTypes()).contains(RequirementAcceptanceOwnerPort.class));
  assertTrue(RequirementAcceptanceOwnerPort.class.isAssignableFrom(Class.forName("com.yunect.devflow.app.TenantScopedRequirementAcceptanceOwners")));
 }
}
