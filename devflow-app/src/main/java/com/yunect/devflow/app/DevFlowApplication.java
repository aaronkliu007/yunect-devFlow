package com.yunect.devflow.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class DevFlowApplication {

    public static void main(String[] args) {
        if (java.util.Arrays.asList(args).contains("--devflow-copy-legacy-capacity-tenant")) {
            if (args.length != 1) throw new IllegalArgumentException("legacy capacity tenant copy accepts no additional arguments");
            try { LegacyCapacityTenantMigration.run(System.getenv(),System.out); }
            catch (java.sql.SQLException exception) { throw new IllegalStateException("legacy capacity tenant copy failed", exception); }
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-copy-legacy-capacity-global")) {
            if (args.length != 1) throw new IllegalArgumentException("legacy capacity global copy accepts no additional arguments");
            try { LegacyGlobalDataMigration.run(System.getenv(),System.out,LegacyGlobalDataMigration.Kind.CAPACITY); }
            catch (java.sql.SQLException exception) { throw new IllegalStateException("legacy capacity global copy failed", exception); }
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-copy-legacy-personal-global")) {
            if (args.length != 1) throw new IllegalArgumentException("legacy personal global copy accepts no additional arguments");
            try { LegacyGlobalDataMigration.run(System.getenv(),System.out); }
            catch (java.sql.SQLException exception) { throw new IllegalStateException("legacy personal global copy failed", exception); }
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-copy-legacy-deferred")) {
            if (args.length != 1) throw new IllegalArgumentException("legacy deferred copy accepts no additional arguments");
            try { LegacyDeferredMigration.run(System.getenv(),System.out); }
            catch (java.sql.SQLException exception) { throw new IllegalStateException("legacy deferred copy failed", exception); }
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-inspect-legacy-split")) {
            if (args.length != 1) throw new IllegalArgumentException("legacy split inventory accepts no additional arguments");
            try { LegacySplitInventory.run(LocalCommandDataSource.from(LocalTenantBootstrapCommand.loadConfiguration(System.getenv())), System.out); }
            catch (java.sql.SQLException exception) { throw new IllegalStateException("legacy inventory failed", exception); }
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-check-isolation")) {
            if (args.length != 1) throw new IllegalArgumentException("isolation check accepts no additional arguments");
            var environment = LocalTenantBootstrapCommand.loadConfiguration(System.getenv());
            TenantReadinessPreflight.run(environment, System.out);
            TenantReadIsolationAudit.run(environment, System.out);
            TenantWriteIsolationAudit.run(environment, System.out);
            System.out.println("Isolation checks completed. These samples do not establish pilot or production readiness.");
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-audit-write-isolation")) {
            if (args.length != 1) throw new IllegalArgumentException("write isolation audit accepts no additional arguments");
            TenantWriteIsolationAudit.run(LocalTenantBootstrapCommand.loadConfiguration(System.getenv()), System.out);
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-audit-read-isolation")) {
            if (args.length != 1) throw new IllegalArgumentException("read isolation audit accepts no additional arguments");
            TenantReadIsolationAudit.run(LocalTenantBootstrapCommand.loadConfiguration(System.getenv()), System.out);
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-backup-inventory")) {
            if (args.length != 1) throw new IllegalArgumentException("backup inventory accepts no additional arguments");
            try { BackupResourceInventory.run(LocalTenantBootstrapCommand.loadConfiguration(System.getenv())); }
            catch (Exception exception) { throw new IllegalStateException("backup inventory generation failed", exception); }
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-provision-account")) {
            if (args.length != 1)
                throw new IllegalArgumentException("account provisioning accepts no additional arguments");
            LocalAccountBootstrapCommand.runAdditional(System.getenv(), System.console());
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-provision-tenant")) {
            if (args.length != 1)
                throw new IllegalArgumentException("tenant provisioning accepts no additional arguments");
            LocalTenantBootstrapCommand.runAdditional(System.getenv(), System.console());
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-reset-local-password")) {
            if (args.length != 1) throw new IllegalArgumentException("password reset accepts no additional arguments");
            LocalPasswordResetCommand.run(System.getenv(), System.console());
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-check-readiness")) {
            if (args.length != 1) throw new IllegalArgumentException("readiness check accepts no additional arguments");
            TenantReadinessPreflight.run(LocalTenantBootstrapCommand.loadConfiguration(System.getenv()), System.out);
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-validate-resources")) {
            if (args.length != 1)
                throw new IllegalArgumentException("resource validation accepts no additional arguments");
            TenantModuleResourceValidation.run(LocalTenantBootstrapCommand.loadConfiguration(System.getenv()), System.out);
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-bootstrap-tenant")) {
            if (args.length != 1) throw new IllegalArgumentException("bootstrap accepts no additional arguments");
            LocalTenantBootstrapCommand.run(System.getenv(), System.console());
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-bootstrap-account")) {
            if (args.length != 1) throw new IllegalArgumentException("bootstrap accepts no additional arguments");
            LocalAccountBootstrapCommand.run(System.getenv(), System.console());
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-migrate-tenant-modules")) {
            if (args.length != 1)
                throw new IllegalArgumentException("tenant module migration accepts no additional arguments");
            TenantModuleSchemaMigration.run(LocalTenantBootstrapCommand.loadConfiguration(System.getenv()), System.out);
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-migrate-control")) {
            if (args.length != 1)
                throw new IllegalArgumentException("control migration accepts no additional arguments");
            ControlSchemaMigration.run(System.getenv());
            return;
        }
        if (java.util.Arrays.asList(args).contains("--devflow-migrate-core")) {
            if (args.length != 1) throw new IllegalArgumentException("core migration accepts no additional arguments");
            CoreSchemaMigration.run(System.getenv());
            return;
        }
        if (java.util.Arrays.stream(args).anyMatch(arg -> arg.startsWith("--devflow-migrate"))) {
            if (args.length != 1 || !args[0].startsWith("--devflow-migrate="))
                throw new IllegalArgumentException("invalid migration command");
            var modules = CoreSchemaMigration.parseModules(args[0].substring("--devflow-migrate=".length()));
            CoreSchemaMigration.run(System.getenv(), modules);
            return;
        }
        SpringApplication.run(DevFlowApplication.class, args);
    }
}
