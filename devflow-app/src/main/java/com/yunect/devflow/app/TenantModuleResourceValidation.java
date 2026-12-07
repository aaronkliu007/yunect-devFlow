package com.yunect.devflow.app;

import java.io.PrintStream;
import java.util.Objects;
import org.springframework.core.env.Environment;

/** Read-only connectivity and identity check; does not authorize deployment. */
final class TenantModuleResourceValidation {
 private TenantModuleResourceValidation() { }
 static void run(Environment environment,PrintStream output){
  Objects.requireNonNull(output,"output is required");
  try(var ignored=TenantModuleResourcePools.open(environment)) { /* validated during opening */ }
  output.println("Tenant resource identity check passed; privileges, migrations and routing are not verified.");
 }
}
