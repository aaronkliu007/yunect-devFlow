package com.yunect.devflow.app;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TenantModuleResourcePoolsTest {
 @Test void validationCommandReadsTheConfiguredApplicationFile(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
  java.nio.file.Files.writeString(directory.resolve("application.yml"), "spring:\n  datasource:\n    url: jdbc:h2:mem:config-check\n");
  var previous=System.getProperty("spring.config.location");
  try {
   System.setProperty("spring.config.location", directory.toUri().toString());
   var error=assertThrows(IllegalArgumentException.class,()->DevFlowApplication.main(new String[]{"--devflow-validate-resources"}));
   assertEquals("a MySQL control database URL is required",error.getMessage());
  } finally {if(previous==null)System.clearProperty("spring.config.location");else System.setProperty("spring.config.location",previous);}
 }
 @Test void migrationCommandReadsTheConfiguredApplicationFile(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
  java.nio.file.Files.writeString(directory.resolve("application.yml"), "devflow:\n  data-isolation:\n    mode: tenant-module\n");
  var previous=System.getProperty("spring.config.location");
  try {
   System.setProperty("spring.config.location", directory.toUri().toString());
   var error=assertThrows(IllegalArgumentException.class,()->DevFlowApplication.main(new String[]{"--devflow-migrate-tenant-modules"}));
   assertEquals("invalid tenant resources",error.getMessage());
  } finally {if(previous==null)System.clearProperty("spring.config.location");else System.setProperty("spring.config.location",previous);}
 }
 @Test void rejectsDuplicateMappingsAndUnboundedPoolsBeforeOpeningConnections(){
  var a=new TenantModuleResourcePools.Spec("team","project","jdbc:mysql://127.0.0.1/test","user","secret",2);
  var b=new TenantModuleResourcePools.Spec("team","project","jdbc:mysql://127.0.0.1/other","user2","secret2",2);
  assertThrows(IllegalArgumentException.class,()->TenantModuleResourcePools.validate(List.of(a,b),8));
  assertThrows(IllegalArgumentException.class,()->TenantModuleResourcePools.validate(List.of(a),1));
  assertThrows(IllegalArgumentException.class,()->TenantModuleResourcePools.validate(List.of(new TenantModuleResourcePools.Spec("team","project","jdbc:h2:mem:test","user","secret",1)),8));
  assertThrows(IllegalArgumentException.class,()->TenantModuleResourcePools.validate(List.of(new TenantModuleResourcePools.Spec("team","project","jdbc:mysql://user:secret@localhost/db","user","secret",1)),8));
  assertThrows(IllegalArgumentException.class,()->TenantModuleResourcePools.validate(List.of(new TenantModuleResourcePools.Spec("team","project","jdbc:mysql://localhost/db?%70assword=secret","user","secret",1)),8));
  assertThrows(IllegalArgumentException.class,()->TenantModuleResourcePools.open(new org.springframework.mock.env.MockEnvironment()));
  assertFalse(a.toString().contains("secret"));
 }
 @Test void validationCommandFailsClosedWithoutConfiguration(){
  var output=new java.io.ByteArrayOutputStream();
  assertThrows(IllegalArgumentException.class,()->TenantModuleResourceValidation.run(new org.springframework.mock.env.MockEnvironment(),new java.io.PrintStream(output)));
  assertEquals("",output.toString(java.nio.charset.StandardCharsets.UTF_8));
  assertThrows(IllegalArgumentException.class,()->DevFlowApplication.main(new String[]{"--devflow-validate-resources","--server.port=1234"}));
  assertThrows(IllegalArgumentException.class,()->DevFlowApplication.main(new String[]{"--devflow-check-readiness","--server.port=1234"}));
 }
 @Test void readsIndexedResourceNamesFromSystemEnvironment(){
  var env=new org.springframework.mock.env.MockEnvironment();
  env.getPropertySources().addFirst(new org.springframework.core.env.SystemEnvironmentPropertySource("systemEnvironment",java.util.Map.of(
    "DEVFLOW_DATA_ISOLATION_RESOURCES_0_TENANT","team","DEVFLOW_DATA_ISOLATION_RESOURCES_0_MODULE","project",
    "DEVFLOW_DATA_ISOLATION_RESOURCES_0_URL","jdbc:mysql://localhost/db","DEVFLOW_DATA_ISOLATION_RESOURCES_0_USERNAME","user",
    "DEVFLOW_DATA_ISOLATION_RESOURCES_0_PASSWORD","secret","DEVFLOW_DATA_ISOLATION_RESOURCES_0_MAX_POOL_SIZE","2",
    "DEVFLOW_DATA_ISOLATION_MAX_CONNECTIONS","2")));
  var specs=org.springframework.boot.context.properties.bind.Binder.get(env).bind("devflow.data-isolation.resources",org.springframework.boot.context.properties.bind.Bindable.listOf(TenantModuleResourcePools.Spec.class)).get();
  assertEquals(2,specs.getFirst().maxPoolSize());
  assertEquals(2,org.springframework.boot.context.properties.bind.Binder.get(env).bind("devflow.data-isolation.max-connections",Integer.class).get());
  TenantModuleResourcePools.validate(specs,2);
 }
}
