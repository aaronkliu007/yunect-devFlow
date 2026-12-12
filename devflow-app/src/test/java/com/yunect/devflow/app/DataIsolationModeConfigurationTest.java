package com.yunect.devflow.app;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;

class DataIsolationModeConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(DeploymentSecurityConfiguration.class);

    @Test void applicationReportsDisabledModuleBeforeCreatingDependentBeans() {
        for (var module : new String[]{"project", "work-item", "requirement"}) {
            new ApplicationContextRunner().withUserConfiguration(DevFlowApplication.class)
                    .withPropertyValues("devflow." + module + ".api.enabled=true",
                            "devflow.modules." + module + ".enabled=false")
                    .run(context -> assertThat(context).hasFailed().getFailure()
                            .hasMessageContaining("devflow." + module + ".api.enabled")
                            .hasMessageContaining("devflow.modules." + module + ".enabled"));
        }
    }

    @Test void isolatedLocalProfileRequiresLocalAuthAndNeverOpensPilotOrProduction() {
        var isolation = new ApplicationContextRunner().withUserConfiguration(DataIsolationModeConfiguration.class)
                .withPropertyValues("spring.profiles.active=isolation-dev", "devflow.data-isolation.mode=tenant-module",
                        "devflow.local-auth.enabled=true", "yun.oidc.mode=off",
                        "devflow.authorization.mode=database", "spring.datasource.url=jdbc:mysql://localhost/devflow",
                        "server.address=127.0.0.1");
        isolation.run(context -> assertThat(context).hasNotFailed());
        isolation.withPropertyValues("devflow.local-auth.enabled=false").run(context -> assertThat(context).hasFailed());
        isolation.withPropertyValues("devflow.authorization.mode=memory").run(context -> assertThat(context).hasFailed());
        isolation.withPropertyValues("yun.oidc.mode=resource-server").run(context -> assertThat(context).hasFailed());
        isolation.withPropertyValues("yun.oidc.mode=resource-server", "yun.oidc.external-security-chain=true")
                .run(context -> assertThat(context).hasNotFailed());
        isolation.withPropertyValues("spring.datasource.url=jdbc:h2:mem:test").run(context -> assertThat(context).hasFailed());
        for (var profile : new String[]{"pilot", "prod", "production"})
            isolation.withPropertyValues("spring.profiles.active=isolation-dev," + profile).run(context -> assertThat(context).hasFailed());
    }

    @Test void localIsolationRequiresLoopbackForApplicationAndSeparateManagementServer() {
        var local = new ApplicationContextRunner().withUserConfiguration(DataIsolationModeConfiguration.class)
                .withPropertyValues("spring.profiles.active=isolation-dev", "devflow.data-isolation.mode=tenant-module",
                        "devflow.local-auth.enabled=true", "yun.oidc.mode=off",
                        "devflow.authorization.mode=database", "spring.datasource.url=jdbc:mysql://localhost/devflow");
        local.run(context -> assertThat(context).hasFailed());
        for (var address : new String[]{"0.0.0.0", "::", "192.168.1.1", "localhost"})
            local.withPropertyValues("server.address=" + address).run(context -> assertThat(context).hasFailed());
        for (var address : new String[]{"127.0.0.1", "::1"})
            local.withPropertyValues("server.address=" + address).run(context -> assertThat(context).hasNotFailed());
        local.withPropertyValues("server.address=127.0.0.1", "management.server.port=8081")
                .run(context -> assertThat(context).hasFailed());
        local.withPropertyValues("server.address=127.0.0.1", "management.server.port=8081", "management.server.address=0.0.0.0")
                .run(context -> assertThat(context).hasFailed());
        local.withPropertyValues("server.address=127.0.0.1", "management.server.port=8081", "management.server.address=127.0.0.1")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test void sharedModeIsTheOnlyCurrentlyImplementedMode() {
        var isolation = new ApplicationContextRunner().withUserConfiguration(DataIsolationModeConfiguration.class);
        isolation.run(context -> assertThat(context).hasNotFailed());
        isolation.withPropertyValues("devflow.data-isolation.mode=shared")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test void isolationRequirementDoesNotSilentlyFallBackToSharedStorage() {
        var isolation = new ApplicationContextRunner().withUserConfiguration(DataIsolationModeConfiguration.class);
        isolation.withPropertyValues("devflow.data-isolation.mode=tenant-module")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasMessage("tenant-module data isolation is not available in the application"));
        isolation.withPropertyValues("devflow.data-isolation.mode=tennat-module")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasMessage("unsupported devflow.data-isolation.mode"));
    }

    @Test void sharedModeCannotBeMistakenForPilotOrProductionIsolation() {
        var isolation = new ApplicationContextRunner().withUserConfiguration(DataIsolationModeConfiguration.class);
        for (var profile : new String[]{"pilot", "prod", "production"}) {
            isolation.withPropertyValues("spring.profiles.active=" + profile)
                    .run(context -> assertThat(context).hasFailed().getFailure()
                            .hasMessage("pilot and production profiles require tenant-module data isolation, which is not available"));
            isolation.withPropertyValues("spring.profiles.active=" + profile, "devflow.data-isolation.mode=shared")
                    .run(context -> assertThat(context).hasFailed().getFailure()
                            .hasMessage("pilot and production profiles require tenant-module data isolation, which is not available"));
        }
        new ApplicationContextRunner().withUserConfiguration(DevFlowApplication.class)
                .withPropertyValues("spring.profiles.active=pilot", "yun.oidc.mode=resource-server", "devflow.authorization.mode=database", "spring.datasource.url=jdbc:mysql://db:3306/devflow", "devflow.identity.live-check.enabled=true")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasMessage("pilot and production profiles require tenant-module data isolation, which is not available"));
    }

    @Test void applicationDiscoversTheStartupGuard() {
        new ApplicationContextRunner().withUserConfiguration(DevFlowApplication.class)
                .withPropertyValues("devflow.data-isolation.mode=tenant-module")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasMessage("tenant-module data isolation is not available in the application"));
    }

    @Test void pilotAndProductionProfilesRequireExplicitIdentityAndDatabaseAuthorization() {
        runner.withPropertyValues("spring.profiles.active=pilot")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("spring.profiles.active=production", "yun.oidc.mode=resource-server", "devflow.authorization.mode=memory")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("spring.profiles.active=prod", "devflow.authorization.mode=database")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("spring.profiles.active=pilot", "yun.oidc.mode=resource-server", "devflow.authorization.mode=database", "spring.datasource.url=jdbc:mysql://db:3306/devflow", "devflow.identity.live-check.enabled=true")
                .run(context -> assertThat(context).hasNotFailed());
        new ApplicationContextRunner().withUserConfiguration(DevFlowApplication.class)
                .withPropertyValues("spring.profiles.active=pilot")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test void pilotRequiresExplicitMysqlDatasource() {
        var configured = runner.withPropertyValues("spring.profiles.active=pilot", "yun.oidc.mode=resource-server", "devflow.authorization.mode=database", "devflow.identity.live-check.enabled=true");
        configured.run(context -> assertThat(context).hasFailed());
        configured.withPropertyValues("spring.datasource.url=jdbc:h2:mem:devflow")
                .run(context -> assertThat(context).hasFailed());
        configured.withPropertyValues("spring.datasource.url=jdbc:mysql://db:3306/devflow")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test void pilotAndProductionMustEnableLiveTokenStatusCheck() {
        var configured = runner.withPropertyValues("yun.oidc.mode=resource-server", "devflow.authorization.mode=database",
                "spring.datasource.url=jdbc:mysql://db:3306/devflow");
        for (var profile : new String[]{"pilot", "prod", "production"}) {
            configured.withPropertyValues("spring.profiles.active=" + profile)
                    .run(context -> assertThat(context).hasFailed());
            configured.withPropertyValues("spring.profiles.active=" + profile, "devflow.identity.live-check.enabled=false")
                    .run(context -> assertThat(context).hasFailed());
            configured.withPropertyValues("spring.profiles.active=" + profile, "devflow.identity.live-check.enabled=yes")
                    .run(context -> assertThat(context).hasFailed());
            configured.withPropertyValues("spring.profiles.active=" + profile, "devflow.identity.live-check.enabled=true")
                    .run(context -> assertThat(context).hasNotFailed());
        }
    }
}
