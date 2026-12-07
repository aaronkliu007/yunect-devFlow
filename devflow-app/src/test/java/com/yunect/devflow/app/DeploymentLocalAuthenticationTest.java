package com.yunect.devflow.app;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;

class DeploymentLocalAuthenticationTest {
 @Test void pilotCanSelectLocalAuthenticationWithoutIdentityService() {
  var runner=new ApplicationContextRunner().withUserConfiguration(DeploymentSecurityConfiguration.class)
   .withPropertyValues("spring.profiles.active=pilot","spring.datasource.url=jdbc:mysql://localhost/devflow","devflow.authorization.mode=database");
  runner.withPropertyValues("devflow.local-auth.enabled=true","yun.oidc.mode=off").run(c->assertThat(c).hasNotFailed());
  runner.withPropertyValues("devflow.local-auth.enabled=false","yun.oidc.mode=off").run(c->assertThat(c).hasFailed());
  runner.withPropertyValues("devflow.local-auth.enabled=true","yun.oidc.mode=off","devflow.authorization.mode=memory").run(c->assertThat(c).hasFailed());
 }
}
