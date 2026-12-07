package com.yunect.devflow.app;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** Rejects isolation modes that the production composition root does not implement yet. */
@Configuration(proxyBeanMethods = false)
class DataIsolationModeConfiguration {
    @Bean
    static BeanFactoryPostProcessor validateDataIsolationMode(Environment environment) {
        return factory -> {
            String mode = environment.getProperty("devflow.data-isolation.mode", "shared");
            if ("tenant-module".equals(mode))
                throw new IllegalStateException("tenant-module data isolation is not available in the application");
            if (!"shared".equals(mode))
                throw new IllegalStateException("unsupported devflow.data-isolation.mode");
            if (environment.acceptsProfiles(Profiles.of("pilot", "prod", "production")))
                throw new IllegalStateException("pilot and production profiles require tenant-module data isolation, which is not available");
        };
    }
}
