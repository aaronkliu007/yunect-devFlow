package com.yunect.devflow.app;

import java.net.URI;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.yunect.foundation.oidc.OidcLiveIntrospection;
import org.yunect.foundation.oidc.TrustedOidcTransport;

/** Optional online token-status check layered on Foundation's local JWT validation. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "devflow.identity.live-check.enabled", havingValue = "true")
@ConditionalOnExpression("'${yun.oidc.mode:off}' == 'resource-server'")
class LiveIdentityConfiguration {
    @Bean @Primary
    JwtDecoder activeIdentityTokenDecoder(@Qualifier("foundationOidcJwtDecoder") JwtDecoder local,
            TrustedOidcTransport transport, Environment environment) {
        return OidcLiveIntrospection.decoder(local,
                URI.create(environment.getRequiredProperty("devflow.identity.introspection-uri")),
                environment.getRequiredProperty("devflow.identity.introspection-client-id"),
                environment.getRequiredProperty("devflow.identity.introspection-client-secret"), transport.restTemplate());
    }
}
