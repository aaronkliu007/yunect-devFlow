package com.yunect.devflow.app;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.local.LocalAccountStore;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import java.io.Console;
import java.util.Arrays;
import java.util.Map;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.core.env.Environment;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;

/** Offline setup for the first tenant; the owner must authenticate locally. */
final class LocalTenantBootstrapCommand {
    private LocalTenantBootstrapCommand() {}

    static void run(Map<String, String> env, Console console) {
        run(env, console, false, loadConfiguration(env));
    }

    static void runAdditional(Map<String, String> env, Console console) {
        run(env, console, true, loadConfiguration(env));
    }

    static Environment loadConfiguration(Map<String, String> env) {
        var configuration = new StandardEnvironment();
        configuration.getPropertySources().replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                        new java.util.HashMap<String, Object>(env)));
        ConfigDataEnvironmentPostProcessor.applyTo(configuration);
        return configuration;
    }

    static void run(Map<String, String> env, Console console, boolean additional, Environment configuration) {
        if (console == null) throw new IllegalStateException("an interactive console is required");
        var mode = configuration.getProperty("devflow.data-isolation.mode",
                env.getOrDefault("DEVFLOW_DATA_ISOLATION_MODE", "shared"));
        if (!"shared".equals(mode) && !"tenant-module".equals(mode))
            throw new IllegalStateException("unsupported database mode");
        var source = LocalCommandDataSource.from(configuration);
        var username = console.readLine("本地账号登录名: ");
        char[] password = null;
        try {
            password = console.readPassword("本地账号密码: ");
            var account = new LocalAccountStore(source, new Pbkdf2PasswordHasher())
                    .authenticate(username, password)
                    .orElseThrow(() -> new IllegalArgumentException("authentication failed"));
            var tenant = new TenantId(console.readLine("租户标识（小写字母、数字、下划线或连字符）: "));
            var name = console.readLine("租户名称: ");
            var bootstrap = new JdbcTenantBootstrap(source);
            var owner = new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER, account.toString(), true);
            Runnable resourceCheck = () -> { if ("tenant-module".equals(mode)) verifyResources(source, tenant, configuration); };
            if (additional) bootstrap.createAdditional(tenant, name, owner, resourceCheck);
            else bootstrap.createFirst(tenant, name, owner, resourceCheck);
            console.printf("租户已创建，本地账号已成为租户管理员。%n");
            if ("tenant-module".equals(mode)) console.printf("请重启运行中的 DevFlow，以加载已配置的租户资源。%n");
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
    }

    private static void verifyResources(DriverManagerDataSource control, TenantId tenant, Environment configuration) {
        try (var pools = TenantModuleResourcePools.open(configuration)) {
            var resources = pools.sources().resourcesForMigration();
            MySqlTenantResourceValidator.validateControl(control, resources);
            var required = new java.util.HashSet<>(TenantResourceCoverage.validate(control, resources.keySet(), configuration));
            required.addAll(TenantResourceCoverage.requireTenant(tenant, resources.keySet(), configuration));
            for (var key : required) {
                try {
                    TenantModuleSchemaReadiness.verify(key.module(), resources.get(key));
                } catch (RuntimeException failure) {
                    throw new IllegalStateException("tenant module schema not ready: tenant=" + key.tenant().value()
                            + " module=" + key.module(), failure);
                }
            }
        } catch (IllegalArgumentException failure) {
            throw new IllegalStateException("tenant resources must be configured before provisioning", failure);
        }
    }

}
