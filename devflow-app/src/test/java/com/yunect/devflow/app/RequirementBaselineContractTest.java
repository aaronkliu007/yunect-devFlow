package com.yunect.devflow.app;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class RequirementBaselineContractTest {
 @Test void changeAndBaselineControllersUsePublicTenantRoutedContracts() throws Exception {
  var changes=Class.forName("com.yunect.devflow.requirement.api.RequirementChangePort");
  var baselines=Class.forName("com.yunect.devflow.baseline.api.ProjectBaselinePort");
  assertTrue(changes.isAssignableFrom(Class.forName("com.yunect.devflow.app.TenantScopedRequirementChanges")));
  assertTrue(baselines.isAssignableFrom(Class.forName("com.yunect.devflow.app.TenantScopedProjectBaseline")));
  var parameters=java.util.Arrays.asList(RequirementChangeController.class.getConstructors()[0].getParameterTypes());
  assertTrue(parameters.contains(changes));assertTrue(parameters.contains(baselines));
 }
}
