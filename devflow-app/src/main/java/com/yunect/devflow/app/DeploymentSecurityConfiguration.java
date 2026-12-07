package com.yunect.devflow.app;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** Explicit pilot and production profiles must not silently use development authorization. */
@Configuration(proxyBeanMethods = false)
class DeploymentSecurityConfiguration {
    @Bean
    static BeanFactoryPostProcessor validateDeploymentSecurity(Environment environment) {
        return factory -> {
            if (environment.acceptsProfiles(Profiles.of("pilot", "prod", "production"))) {
                boolean local=environment.getProperty("devflow.local-auth.enabled",Boolean.class,false)
                        && "off".equals(environment.getProperty("yun.oidc.mode","off"));
                boolean oidc="resource-server".equals(environment.getProperty("yun.oidc.mode"));
                if ((!local && !oidc)
                        || !"database".equals(environment.getProperty("devflow.authorization.mode"))) {
                    throw new IllegalStateException("pilot and production profiles require local or OIDC authentication and database authorization");
                }
                String url = environment.getProperty("spring.datasource.url", "");
                if (!url.startsWith("jdbc:mysql://"))
                    throw new IllegalStateException("pilot and production profiles require an explicit MySQL datasource URL");
                // Match @ConditionalOnProperty's value rules; Boolean conversion also accepts "yes".
                if (oidc && !"true".equalsIgnoreCase(environment.getProperty("devflow.identity.live-check.enabled")))
                    throw new IllegalStateException("pilot and production profiles require live token status checking");
            }
        };
    }
}
