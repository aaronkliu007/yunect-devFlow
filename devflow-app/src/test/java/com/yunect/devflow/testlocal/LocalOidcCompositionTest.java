package com.yunect.devflow.testlocal;

import com.yunect.devflow.app.LocalSecurityConfiguration;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import com.yunect.devflow.security.local.*;
import java.net.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.yunect.foundation.oidc.FoundationOidcAutoConfiguration;
import org.yunect.foundation.oidc.TrustedOidcTransport;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

public class LocalOidcCompositionTest {
 private static final String ISSUER="https://identity.example.test", JWKS=ISSUER+"/oauth2/jwks";
 @TestConfiguration(proxyBeanMethods=false) @Profile("oidc-composition") @EnableWebMvc
 public static class Web {
  static final RSAKey KEY;
  public static final AtomicInteger JWKS_REQUESTS=new AtomicInteger();
  static {try{KEY=new RSAKeyGenerator(2048).keyID("test").generate();}catch(Exception e){throw new IllegalStateException(e);}}
  @Bean LocalSessionService sessions(){return mock(LocalSessionService.class);}
  @Bean LocalApiKeyService keys(){return mock(LocalApiKeyService.class);}
  @Bean LocalAccountStore accounts(){return mock(LocalAccountStore.class);}
  @Bean Probe probe(){return new Probe();}
  @Bean(destroyMethod="close") public TrustedOidcTransport controlledTransport() throws Exception {
   var transport=new TrustedOidcTransport(Map.of(URI.create(ISSUER),List.of()),Map.of(),host->{try{return new InetAddress[]{InetAddress.getByName("8.8.8.8")};}catch(UnknownHostException e){throw new IllegalStateException(e);}});
   MockRestServiceServer.bindTo(transport.restTemplate()).build().expect(manyTimes(),requestTo(JWKS))
     .andRespond(request->{JWKS_REQUESTS.incrementAndGet();return withSuccess(new JWKSet(KEY.toPublicJWK()).toString(),MediaType.APPLICATION_JSON).createResponse(request);});return transport;
  }
  public static String token(String audience,String issuer) throws Exception {
   var now=Instant.now();var jwt=new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").type(new JOSEObjectType("at+jwt")).build(),
     new JWTClaimsSet.Builder().issuer(issuer).subject("external-user").audience(audience).jwtID(UUID.randomUUID().toString())
       .claim("client_id","client").claim("scope","product:read").issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300))).build());
   jwt.sign(new RSASSASigner(KEY));return jwt.serialize();
  }
 }
 @Profile("oidc-probe") @RestController static class Probe {@GetMapping({"/private","/api/open/v1/me"}) String identity(JwtAuthenticationToken auth){return auth.getToken().getSubject();}}
 @Test void signedOidcAndLocalSessionsShareOneChainAndRejectInvalidCredentials() throws Exception {
  var localId=UUID.randomUUID();var localToken="a".repeat(43);Web.JWKS_REQUESTS.set(0);
  new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(FoundationOidcAutoConfiguration.class))
   .withUserConfiguration(Web.class,LocalSecurityConfiguration.class)
   .withPropertyValues("spring.profiles.active=oidc-composition,oidc-probe","devflow.local-auth.enabled=true","yun.oidc.mode=resource-server","yun.oidc.external-security-chain=true",
     "yun.oidc.issuer="+ISSUER,"yun.oidc.audience=devflow","yun.oidc.jwk-set-uri="+JWKS)
   .run(context->{assertThat(context).hasNotFailed();var sessions=context.getBean(LocalSessionService.class);when(sessions.authenticate(localToken)).thenReturn(Optional.of(localId));
    var mvc=MockMvcBuilders.webAppContextSetup((WebApplicationContext)context.getSourceApplicationContext()).apply(springSecurity()).build();
    mvc.perform(get("/private").header("Authorization","Bearer "+localToken)).andExpect(status().isOk()).andExpect(content().string(localId.toString()));
    assertThat(Web.JWKS_REQUESTS.get()).isZero();
    mvc.perform(get("/private").header("Authorization","Bearer "+Web.token("devflow",ISSUER))).andExpect(status().isOk()).andExpect(content().string("external-user"));
    assertThat(Web.JWKS_REQUESTS.get()).isPositive();
    mvc.perform(get("/api/open/v1/me").header("Authorization","Bearer "+Web.token("devflow",ISSUER))).andExpect(status().isUnauthorized());
    var keys=context.getBean(LocalApiKeyService.class);
    when(keys.authenticate("key")).thenReturn(Optional.of(new LocalApiKeyService.Identity(UUID.randomUUID(),localId,Set.of())));
    mvc.perform(get("/api/open/v1/me").header("X-API-Key","key").header("Authorization","Bearer "+Web.token("devflow",ISSUER))).andExpect(status().isOk()).andExpect(content().string(localId.toString()));
    mvc.perform(get("/private").header("Authorization","Bearer "+Web.token("wrong",ISSUER))).andExpect(status().isUnauthorized());
    mvc.perform(get("/private").header("Authorization","Bearer "+Web.token("devflow","https://wrong.example.test"))).andExpect(status().isUnauthorized());
    when(sessions.authenticate(localToken)).thenReturn(Optional.empty());mvc.perform(get("/private").header("Authorization","Bearer "+localToken)).andExpect(status().isUnauthorized());
   });
 }
}
