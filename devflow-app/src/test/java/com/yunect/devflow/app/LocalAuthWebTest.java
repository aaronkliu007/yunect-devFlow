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
}
