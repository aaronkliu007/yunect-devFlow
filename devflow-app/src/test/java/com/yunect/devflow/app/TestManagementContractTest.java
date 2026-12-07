package com.yunect.devflow.app;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class TestManagementContractTest {
 @Test void routesWholeTestWorkflowThroughPublicContract() throws Exception {
  var contract=Class.forName("com.yunect.devflow.test.api.TestManagementPort");
  assertTrue(contract.isAssignableFrom(Class.forName("com.yunect.devflow.test.internal.TestManagementService")));
  assertTrue(contract.isAssignableFrom(Class.forName("com.yunect.devflow.app.TenantScopedTestManagement")));
  assertTrue(java.util.Arrays.asList(TestManagementController.class.getConstructors()[0].getParameterTypes()).contains(contract));
  assertTrue(java.util.Arrays.asList(DeliveryQualityOverviewController.class.getConstructors()[0].getParameterTypes()).contains(contract));
  for(var method:Class.forName("com.yunect.devflow.test.internal.TestManagementService").getDeclaredMethods()) {
   var parameters=method.getParameterTypes();
   if(java.lang.reflect.Modifier.isPublic(method.getModifiers()) && parameters.length>=2
      && parameters[0]==com.yunect.devflow.security.api.TrustedRequestContext.class
      && parameters[1]==com.yunect.devflow.project.api.ProjectRef.class) {
    assertNotNull(contract.getMethod(method.getName(),parameters),method.toString());
   }
  }
 }
}
