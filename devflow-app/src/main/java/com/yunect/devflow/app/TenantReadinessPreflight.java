package com.yunect.devflow.app;

import java.io.PrintStream;
import java.util.Objects;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Read-only configuration and schema preflight; it is not a deployment approval. */
final class TenantReadinessPreflight {
 private TenantReadinessPreflight() { }
 static void run(Environment environment,PrintStream output) {
  Objects.requireNonNull(environment);Objects.requireNonNull(output);
  if(!"tenant-module".equals(environment.getProperty("devflow.data-isolation.mode")))throw new IllegalArgumentException("readiness check requires tenant-module data isolation");
  var url=required(environment,"spring.datasource.url");if(!url.startsWith("jdbc:mysql://"))throw new IllegalArgumentException("a MySQL control database URL is required");
  var control=new DriverManagerDataSource(url,required(environment,"spring.datasource.username"),required(environment,"spring.datasource.password"));
  ControlSchemaReadiness.verify(control,"classpath:db/migration/tenant","flyway_schema_history");
  if(environment.getProperty("devflow.local-auth.enabled",Boolean.class,false))ControlSchemaReadiness.verify(control,"classpath:db/migration/local_auth","flyway_local_auth_schema_history");
  if(environment.getProperty("devflow.modules.personal-workbench.enabled",Boolean.class,false))ControlSchemaReadiness.verify(control,"classpath:db/migration/personal_global","flyway_personal_global_history");
  if(environment.getProperty("devflow.modules.capacity.enabled",Boolean.class,false))ControlSchemaReadiness.verify(control,"classpath:db/migration/capacity_global","flyway_capacity_global_history");
  int tenants=Objects.requireNonNull(new JdbcTemplate(control).queryForObject("SELECT COUNT(*) FROM tenant_registry WHERE status='ACTIVE'",Integer.class));
  if(tenants==0)throw new IllegalStateException("no active tenant is available for readiness checking");
  try(var pools=TenantModuleResourcePools.open(environment)) {
   var resources=pools.sources().resourcesForMigration();MySqlTenantResourceValidator.validateControl(control,resources);
   var keys=TenantResourceCoverage.validate(control,resources.keySet(),environment);
   for(var key:keys)try{TenantModuleSchemaReadiness.verify(key.module(),resources.get(key));}catch(RuntimeException failure){throw new IllegalStateException("tenant module schema not ready: tenant="+key.tenant().value()+" module="+key.module(),failure);}
   keys.stream().sorted(java.util.Comparator.comparing((TenantModuleDataSources.Key key)->key.tenant().value()).thenComparing(TenantModuleDataSources.Key::module)).forEach(key->output.println("checked tenant="+key.tenant().value()+" module="+key.module()));
   output.println("Read-only tenant readiness check passed: active tenants="+tenants+", checked module resources="+keys.size()+". Database grants, routing and pilot/production readiness are not verified.");
  }
 }
 private static String required(Environment environment,String key){var value=environment.getProperty(key);if(value==null||value.isBlank())throw new IllegalArgumentException("control database configuration is required");return value;}
}
