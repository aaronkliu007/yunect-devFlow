package com.yunect.devflow.app;

import java.io.PrintStream;
import java.util.Objects;
import org.springframework.core.env.Environment;

/** Read-only connectivity and identity check; does not authorize deployment. */
final class TenantModuleResourceValidation {
 private TenantModuleResourceValidation() { }
 static void run(Environment environment,PrintStream output){
  Objects.requireNonNull(output,"output is required");
  String url=required(environment,"spring.datasource.url");
  if(!url.startsWith("jdbc:mysql://"))throw new IllegalArgumentException("a MySQL control database URL is required");
  var control=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,
      required(environment,"spring.datasource.username"),required(environment,"spring.datasource.password"));
  try(var pools=TenantModuleResourcePools.open(environment)) {
   MySqlTenantResourceValidator.validateControl(control,pools.sources().resourcesForMigration());
  }
  output.println("Tenant resource identity check passed, including control database; privileges, migrations and routing are not verified.");
 }
 private static String required(Environment environment,String key){var value=environment.getProperty(key);if(value==null || value.isBlank())throw new IllegalArgumentException("control database configuration is required");return value;}
}
