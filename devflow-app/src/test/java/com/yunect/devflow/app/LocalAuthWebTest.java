package com.yunect.devflow.testlocal;

import com.yunect.devflow.app.LocalSecurityConfiguration;
import com.yunect.devflow.app.LocalLoginController;
import com.yunect.devflow.security.local.LocalSessionService;
import com.yunect.devflow.security.local.LocalApiKeyService;
import com.yunect.devflow.security.local.LocalAccountStore;
import java.net.InetAddress;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LocalAuthWebTest {
 @TestConfiguration(proxyBeanMethods=false) @EnableWebMvc
 static class Web {
  @Bean LocalSessionService sessions(){return mock(LocalSessionService.class);}
  @Bean LocalApiKeyService keys(){return mock(LocalApiKeyService.class);}
  @Bean LocalAccountStore accounts(){return mock(LocalAccountStore.class);}
  @Bean LocalLoginController login(LocalSessionService sessions,LocalAccountStore accounts){return new LocalLoginController(sessions,accounts);}
  @Bean Probe probe(){return new Probe();}
 }
 @RestController static class Probe {
  @GetMapping("/private") String identity(JwtAuthenticationToken auth){return auth.getToken().getSubject();}
 }
 @Test void loginAndBearerChecksDoNotRequireIdentityServer() {
  var id=UUID.randomUUID();var token="a".repeat(43);
  new WebApplicationContextRunner().withUserConfiguration(Web.class,LocalSecurityConfiguration.class)
   .withPropertyValues("devflow.local-auth.enabled=true","yun.oidc.mode=off")
   .run(context->{
    assertThat(context).hasNotFailed();var sessions=context.getBean(LocalSessionService.class);
    when(sessions.login(eq("alice"),any(char[].class),any(InetAddress.class))).thenReturn(Optional.of(token));
    when(sessions.authenticate(token)).thenReturn(Optional.of(id));
    var mvc=MockMvcBuilders.webAppContextSetup((WebApplicationContext)context.getSourceApplicationContext()).apply(springSecurity()).build();
    mvc.perform(get("/private")).andExpect(status().isUnauthorized());
    mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"alice\",\"password\":\"password\"}"))
       .andExpect(status().isOk()).andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store"))).andExpect(jsonPath("$.token").value(token));
    mvc.perform(get("/private").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(content().string(id.toString()));
    when(sessions.authenticate(token)).thenReturn(Optional.empty());
    mvc.perform(get("/private").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
   });
 }
 @Test void localSessionsAndOidcTokensCanShareOneChainWithoutIdentityFallback() {
  var localId=UUID.randomUUID();var localToken="a".repeat(43);var decoder=mock(org.springframework.security.oauth2.jwt.JwtDecoder.class);
  var jwt=org.springframework.security.oauth2.jwt.Jwt.withTokenValue("header.payload.signature").header("alg","RS256").issuer("https://identity.example.test").subject("oidc-user").build();
  when(decoder.decode("header.payload.signature")).thenReturn(jwt);
  var spoofed=org.springframework.security.oauth2.jwt.Jwt.withTokenValue("spoof.token.signature").header("alg","RS256").issuer("https://identity.example.test").subject(localId.toString()).claim("client_id","local-session").build();
  when(decoder.decode("spoof.token.signature")).thenReturn(spoofed);
  when(decoder.decode("bad.token.signature")).thenThrow(new org.springframework.security.oauth2.jwt.BadJwtException("invalid"));
  when(decoder.decode("unavailable.token.signature")).thenThrow(new org.springframework.security.oauth2.jwt.JwtException("identity unavailable"));
  new WebApplicationContextRunner().withUserConfiguration(Web.class,LocalSecurityConfiguration.class)
   .withBean(org.springframework.security.oauth2.jwt.JwtDecoder.class,()->decoder)
   .withPropertyValues("devflow.local-auth.enabled=true","yun.oidc.mode=resource-server","yun.oidc.external-security-chain=true")
   .run(context->{
    assertThat(context).hasNotFailed();var sessions=context.getBean(LocalSessionService.class);when(sessions.authenticate(localToken)).thenReturn(Optional.of(localId));
    var mvc=MockMvcBuilders.webAppContextSetup((WebApplicationContext)context.getSourceApplicationContext()).apply(springSecurity()).build();
    mvc.perform(get("/private").header("Authorization","Bearer "+localToken)).andExpect(status().isOk()).andExpect(content().string(localId.toString()));
    mvc.perform(get("/api/local-auth/me").header("Authorization","Bearer "+localToken)).andExpect(status().isOk());
    mvc.perform(get("/api/local-auth/me").header("Authorization","Bearer spoof.token.signature")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/local-auth/profile").header("Authorization","Bearer spoof.token.signature")).andExpect(status().isUnauthorized());
    mvc.perform(put("/api/local-auth/profile").header("Authorization","Bearer spoof.token.signature").contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"impersonated\"}")).andExpect(status().isUnauthorized());
    verify(context.getBean(LocalAccountStore.class),never()).setDisplayName(any(),any());
    mvc.perform(post("/api/local-auth/password").header("Authorization","Bearer spoof.token.signature").contentType(MediaType.APPLICATION_JSON).content("{\"currentPassword\":\"x\",\"newPassword\":\"y\"}")).andExpect(status().isUnauthorized());
    verify(context.getBean(LocalAccountStore.class),never()).changePassword(any(),any(),any());
    mvc.perform(get("/private").header("Authorization","Bearer header.payload.signature")).andExpect(status().isOk()).andExpect(content().string("oidc-user"));
    mvc.perform(get("/private").header("Authorization","Bearer bad.token.signature")).andExpect(status().isUnauthorized());
    org.junit.jupiter.api.Assertions.assertThrows(org.springframework.security.authentication.AuthenticationServiceException.class,
      ()->mvc.perform(get("/private").header("Authorization","Bearer unavailable.token.signature")));
    mvc.perform(get("/private").header("Authorization","Bearer "+localToken)).andExpect(status().isOk()).andExpect(content().string(localId.toString()));
    when(sessions.authenticate(localToken)).thenReturn(Optional.empty());mvc.perform(get("/private").header("Authorization","Bearer "+localToken)).andExpect(status().isUnauthorized());
    verify(decoder,never()).decode(localToken);
   });
 }
 @Test void externalIssuerCannotImpersonateReservedLocalIssuer() {
  new WebApplicationContextRunner().withUserConfiguration(Web.class,LocalSecurityConfiguration.class)
   .withBean(org.springframework.security.oauth2.jwt.JwtDecoder.class,()->mock(org.springframework.security.oauth2.jwt.JwtDecoder.class))
   .withPropertyValues("devflow.local-auth.enabled=true","yun.oidc.mode=resource-server","yun.oidc.external-security-chain=true","yun.oidc.issuer=https://devflow.local.invalid")
   .run(context->assertThat(context).hasFailed());
 }
}
