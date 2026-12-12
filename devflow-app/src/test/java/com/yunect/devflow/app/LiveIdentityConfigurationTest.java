package com.yunect.devflow.app;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.yunect.foundation.oidc.TrustedOidcTransport;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class LiveIdentityConfigurationTest {
    @TestConfiguration(proxyBeanMethods = false)
    @Profile("live-identity-unit-test")
    static class LocalIdentity {
        @Bean JwtDecoder foundationOidcJwtDecoder() {
            return token -> Jwt.withTokenValue(token).header("alg", "RS256").subject("alice")
                    .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        }
        @Bean RestTemplate identityRest() { return new RestTemplate(); }
        @Bean TrustedOidcTransport transport(RestTemplate rest) {
            var result = mock(TrustedOidcTransport.class);
            when(result.restTemplate()).thenReturn(rest);
            return result;
        }
    }
    @Test void disabledCheckKeepsLocalDecoderAndEnabledCheckRequiresCredentials() {
        var runner = new ApplicationContextRunner().withUserConfiguration(LocalIdentity.class, LiveIdentityConfiguration.class)
                .withPropertyValues("spring.profiles.active=live-identity-unit-test");
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean("activeIdentityTokenDecoder");
        });
        runner.withPropertyValues("yun.oidc.mode=resource-server", "devflow.identity.live-check.enabled=true",
                "devflow.identity.introspection-uri=https://identity.example.test/introspect")
                .run(context -> assertThat(context).hasFailed());
    }
    @Test void localOnlyModeIgnoresResidualOidcLiveCheckConfiguration() {
        new ApplicationContextRunner().withUserConfiguration(LiveIdentityConfiguration.class, IdentityAvailabilityFilter.class)
                .withPropertyValues("yun.oidc.mode=off", "devflow.identity.live-check.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean("activeIdentityTokenDecoder");
                    assertThat(context).doesNotHaveBean(IdentityAvailabilityFilter.class);
                });
    }
    @Test void liveCheckRejectsRevocationMismatchAndUnavailableIdentity() {
        new ApplicationContextRunner().withUserConfiguration(LocalIdentity.class, LiveIdentityConfiguration.class)
                .withPropertyValues("spring.profiles.active=live-identity-unit-test", "yun.oidc.mode=resource-server", "devflow.identity.live-check.enabled=true",
                        "devflow.identity.introspection-uri=https://identity.example.test/introspect",
                        "devflow.identity.introspection-client-id=test-client", "devflow.identity.introspection-client-secret=test-secret")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var server = MockRestServiceServer.bindTo(context.getBean(RestTemplate.class)).build();
                    server.expect(requestTo("https://identity.example.test/introspect")).andRespond(withSuccess("{\"active\":true,\"sub\":\"alice\"}", org.springframework.http.MediaType.APPLICATION_JSON));
                    server.expect(requestTo("https://identity.example.test/introspect")).andRespond(withSuccess("{\"active\":false}", org.springframework.http.MediaType.APPLICATION_JSON));
                    server.expect(requestTo("https://identity.example.test/introspect")).andRespond(withSuccess("{\"active\":true,\"sub\":\"bob\"}", org.springframework.http.MediaType.APPLICATION_JSON));
                    server.expect(requestTo("https://identity.example.test/introspect")).andRespond(withServerError());
                    var decoder = context.getBean(JwtDecoder.class);
                    assertEquals("alice", decoder.decode("token").getSubject());
                    assertThrows(JwtException.class, () -> decoder.decode("token"));
                    assertThrows(JwtException.class, () -> decoder.decode("token"));
                    assertThrows(JwtException.class, () -> decoder.decode("token"));
                    server.verify();
                });
    }
}
