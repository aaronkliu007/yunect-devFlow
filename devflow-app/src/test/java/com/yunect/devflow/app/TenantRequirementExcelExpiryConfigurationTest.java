package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantId;
import org.junit.jupiter.api.Test;
import javax.sql.DataSource;
import java.util.Map;
import java.util.ArrayList;
import com.yunect.devflow.project.api.ProjectAccessPort;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantRequirementExcelExpiryConfigurationTest {
 @Test void registersOnlyWhenTenantModeAndRequirementApiAreEnabled(){
  var runner=new ApplicationContextRunner().withUserConfiguration(TenantRequirementExcelExpiryConfiguration.class)
   .withBean(TenantModuleDataSources.class,()->new TenantModuleDataSources(Map.of()))
   .withBean(ProjectAccessPort.class,()->mock(ProjectAccessPort.class));
  runner.withPropertyValues("devflow.requirement.api.enabled=true").run(c->assertThat(c).doesNotHaveBean(TenantRequirementExcelExpiryConfiguration.class));
  runner.withPropertyValues("devflow.data-isolation.mode=tenant-module","devflow.modules.requirement.enabled=true","devflow.requirement.api.enabled=true","devflow.requirement.import.cleanup.enabled=false").run(c->assertThat(c).doesNotHaveBean(TenantRequirementExcelExpiryConfiguration.class));
  runner.withPropertyValues("devflow.data-isolation.mode=tenant-module","devflow.modules.requirement.enabled=true","devflow.requirement.api.enabled=true").run(c->assertThat(c).hasSingleBean(TenantRequirementExcelExpiryConfiguration.class));
 }
 @Test void cleansOnlyRequirementStoresAndContinuesAfterOneFailure(){
  var first=mock(DataSource.class);var second=mock(DataSource.class);var project=mock(DataSource.class);
  var sources=new TenantModuleDataSources(Map.of(new TenantModuleDataSources.Key(new TenantId("a"),"requirement"),first,new TenantModuleDataSources.Key(new TenantId("b"),"requirement"),second,new TenantModuleDataSources.Key(new TenantId("a"),"project"),project));
  var visited=new ArrayList<DataSource>();var job=new TenantRequirementExcelExpiryConfiguration(sources,ds->{visited.add(ds);if(ds==first)throw new IllegalStateException("failure");return 1;});
  job.cleanup();assertEquals(2,visited.size());assertTrue(visited.contains(first));assertTrue(visited.contains(second));assertFalse(visited.contains(project));
 }
}
