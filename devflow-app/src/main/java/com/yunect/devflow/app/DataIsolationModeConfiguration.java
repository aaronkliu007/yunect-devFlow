package com.yunect.devflow.app;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** Production remains gated while the explicit local isolation profile enables integration work. */
@Configuration(proxyBeanMethods = false)
class DataIsolationModeConfiguration {
    @Bean
    static BeanFactoryPostProcessor validateDataIsolationMode(Environment environment) {
        return factory -> {
            String mode = environment.getProperty("devflow.data-isolation.mode", "shared");
            boolean localIsolation = environment.acceptsProfiles(Profiles.of("isolation-dev"));
            boolean deployed = environment.acceptsProfiles(Profiles.of("pilot", "prod", "production"));
            if ("tenant-module".equals(mode) && localIsolation && !deployed) {
                String oidc=environment.getProperty("yun.oidc.mode", "off");
                boolean supportedIdentity="off".equals(oidc) || ("resource-server".equals(oidc)
                        && "true".equalsIgnoreCase(environment.getProperty("yun.oidc.external-security-chain")));
                if (!environment.getProperty("devflow.local-auth.enabled", Boolean.class, false)
                        || !supportedIdentity
                        || !"database".equals(environment.getProperty("devflow.authorization.mode"))
                        || !environment.getProperty("spring.datasource.url", "").startsWith("jdbc:mysql://"))
                    throw new IllegalStateException("isolation-dev requires local authentication, database authorization and MySQL");
                if (!isLoopback(environment.getProperty("server.address")))
                    throw new IllegalStateException("isolation-dev requires server.address=127.0.0.1 or ::1");
                String managementPort = environment.getProperty("management.server.port");
                String managementAddress = environment.getProperty("management.server.address");
                if ((managementPort != null && !"-1".equals(managementPort.trim()) || managementAddress != null)
                        && !isLoopback(managementAddress))
                    throw new IllegalStateException("isolation-dev requires a loopback management.server.address");
                org.slf4j.LoggerFactory.getLogger(DataIsolationModeConfiguration.class)
                        .warn("isolation-dev is for local integration only; pilot and production remain unavailable");
                return;
            }
            if ("tenant-module".equals(mode))
                throw new IllegalStateException("tenant-module data isolation is not available in the application");
            if (!"shared".equals(mode))
                throw new IllegalStateException("unsupported devflow.data-isolation.mode");
            if (localIsolation && !deployed)
                throw new IllegalStateException("isolation-dev requires tenant-module data isolation");
            if (environment.acceptsProfiles(Profiles.of("pilot", "prod", "production")))
                throw new IllegalStateException("pilot and production profiles require tenant-module data isolation, which is not available");
        };
    }

    private static boolean isLoopback(String address) {
        return "127.0.0.1".equals(address) || "::1".equals(address);
    }
}
