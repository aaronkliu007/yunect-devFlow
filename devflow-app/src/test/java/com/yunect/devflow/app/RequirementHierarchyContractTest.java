package com.yunect.devflow.app;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class RequirementHierarchyContractTest {
 @Test void hierarchyControllersAndBothImplementationsUsePublicPort() throws Exception {
  var port=Class.forName("com.yunect.devflow.requirement.api.RequirementHierarchyPort");
  assertTrue(port.isAssignableFrom(Class.forName("com.yunect.devflow.requirement.internal.RequirementHierarchyService")));
  assertTrue(port.isAssignableFrom(Class.forName("com.yunect.devflow.app.TenantScopedRequirementHierarchy")));
  assertTrue(java.util.Arrays.asList(RequirementTreeController.class.getConstructors()[0].getParameterTypes()).contains(port));
  assertTrue(java.util.Arrays.asList(RequirementHierarchyController.class.getConstructors()[0].getParameterTypes()).contains(port));
 }
}
