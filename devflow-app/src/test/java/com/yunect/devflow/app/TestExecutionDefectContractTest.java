package com.yunect.devflow.app;

import com.yunect.devflow.test.api.TestExecutionDefectPort;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestExecutionDefectContractTest {
 @Test void controllersDependOnPublicContractAndTenantRouterImplementsIt() {
  assertTrue(java.util.Arrays.asList(TestExecutionDefectLinkController.class.getConstructors()[0].getParameterTypes()).contains(TestExecutionDefectPort.class));
  assertTrue(java.util.Arrays.asList(DefectTestExecutionsController.class.getConstructors()[0].getParameterTypes()).contains(TestExecutionDefectPort.class));
  assertTrue(TestExecutionDefectPort.class.isAssignableFrom(TenantScopedTestExecutionDefects.class));
 }
}
