package com.yunect.devflow.app;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;

class LocalAdditionalTenantCommandTest {
    @Test
    void accountCommandsUseConfiguredControlDatabaseAndRejectInvalidModes() {
        var env=new org.springframework.mock.env.MockEnvironment()
                .withProperty("devflow.data-isolation.mode","tenant-module")
                .withProperty("spring.datasource.url","jdbc:mysql://localhost/control")
                .withProperty("spring.datasource.username","control-user")
                .withProperty("spring.datasource.password","secret");
        var source=LocalCommandDataSource.from(env);
        assertEquals("jdbc:mysql://localhost/control",source.getUrl());
        assertEquals("control-user",source.getUsername());
        env.setProperty("devflow.data-isolation.mode","invalid");
        assertThrows(IllegalStateException.class,()->LocalCommandDataSource.from(env));
        env.setProperty("devflow.data-isolation.mode","tenant-module");
        env.setProperty("spring.datasource.url","jdbc:h2:mem:wrong");
        assertThrows(IllegalArgumentException.class,()->LocalCommandDataSource.from(env));
    }
    @Test
    void standaloneTenantConfigurationLoadsProfilesAndEnvironmentOverrides(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
        java.nio.file.Files.writeString(directory.resolve("application.yml"),
                "devflow:\n  data-isolation:\n    mode: tenant-module\n    max-connections: 1\n    resources:\n      - tenant: team\n        module: project\n        url: jdbc:mysql://localhost/team\n        username: runtime\n        password: example\n        max-pool-size: 1\n  modules:\n    requirement:\n      enabled: true\n");
        java.nio.file.Files.writeString(directory.resolve("application-pilot.yml"),
                "devflow:\n  modules:\n    time:\n      enabled: true\n");
        var env = Map.of("SPRING_CONFIG_LOCATION", directory.toUri().toString(),
                "SPRING_PROFILES_ACTIVE", "pilot", "DEVFLOW_MODULES_REQUIREMENT_ENABLED", "false");
        var configuration = LocalTenantBootstrapCommand.loadConfiguration(env);
        assertEquals("tenant-module", configuration.getProperty("devflow.data-isolation.mode"));
        assertTrue(configuration.getProperty("devflow.modules.time.enabled", Boolean.class, false));
        assertFalse(configuration.getProperty("devflow.modules.requirement.enabled", Boolean.class, true));
        var resources = org.springframework.boot.context.properties.bind.Binder.get(configuration)
                .bind("devflow.data-isolation.resources", org.springframework.boot.context.properties.bind.Bindable.listOf(TenantModuleResourcePools.Spec.class))
                .get();
        assertEquals("team", resources.getFirst().tenant());
        assertEquals("project", resources.getFirst().module());
    }

    @Test
    void requiresInteractiveConsoleAndRejectsExtraArguments() {
        assertThrows(IllegalStateException.class, () -> LocalTenantBootstrapCommand.runAdditional(Map.of(), null));
        assertThrows(IllegalStateException.class, () -> LocalAccountBootstrapCommand.runAdditional(Map.of(), null));
        assertThrows(
                IllegalArgumentException.class,
                () -> DevFlowApplication.main(new String[] {"--devflow-provision-tenant", "--anything"}));
        assertThrows(
                IllegalArgumentException.class,
                () -> DevFlowApplication.main(new String[] {"--devflow-provision-account", "--anything"}));
        assertThrows(
                IllegalArgumentException.class,
                () -> DevFlowApplication.main(new String[] {"--devflow-migrate-control", "--anything"}));
    }

    @Test
    void controlMigrationRequiresExplicitIsolatedModeAndMysql() {
        assertThrows(IllegalStateException.class, () -> ControlSchemaMigration.run(Map.of()));
        assertThrows(
                IllegalStateException.class,
                () -> ControlSchemaMigration.run(Map.of("DEVFLOW_DATA_ISOLATION_MODE", "shared")));
        assertThrows(
                IllegalArgumentException.class,
                () -> ControlSchemaMigration.run(Map.of(
                        "DEVFLOW_DATA_ISOLATION_MODE",
                        "tenant-module",
                        "SPRING_DATASOURCE_URL",
                        "jdbc:h2:mem:control")));
    }
}
