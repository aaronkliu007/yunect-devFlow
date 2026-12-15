package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.workitem.api.DiscussionDrafts;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.yunect.foundation.oidc.FoundationOidcAutoConfiguration;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class DiscussionDraftConfigurationTest {
    private final WebApplicationContextRunner runner=new WebApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(FoundationOidcAutoConfiguration.class)).withUserConfiguration(Fixture.class)
        .withPropertyValues("yun.oidc.mode=resource-server","yun.oidc.issuer=https://identity.example.test",
            "yun.oidc.audience=devflow","yun.oidc.jwk-set-uri=https://identity.example.test/jwks",
            "devflow.authorization.mode=database","devflow.work-item.api.enabled=true");
    @Test void isDisabledByDefaultAndRequiresCompleteConfigurationWhenEnabled() {
        runner.run(ctx->{assertNull(ctx.getStartupFailure());assertTrue(ctx.getBeansOfType(DiscussionDrafts.class).isEmpty());assertEquals(1,ctx.getBeansOfType(JwtDecoder.class).size());});
        runner.withPropertyValues("devflow.discussion-draft.enabled=true").run(ctx->assertNotNull(ctx.getStartupFailure()));
        runner.withPropertyValues("devflow.discussion-draft.enabled=true","devflow.identity.introspection-uri=https://identity.example.test/introspect",
            "devflow.identity.introspection-client-id=id","devflow.identity.introspection-client-secret=secret")
          .run(ctx->{assertNull(ctx.getStartupFailure());assertNotNull(ctx.getBean(DiscussionDrafts.class));assertNotNull(ctx.getBean(DraftLiveVerifier.class));assertEquals(1,ctx.getBeansOfType(JwtDecoder.class).size());});
        runner.withPropertyValues("devflow.discussion-draft.enabled=true","devflow.work-item.api.enabled=false",
            "devflow.identity.introspection-uri=https://identity.example.test/introspect","devflow.identity.introspection-client-id=id","devflow.identity.introspection-client-secret=secret")
          .run(ctx->assertNotNull(ctx.getStartupFailure()));
    }
    @Configuration(proxyBeanMethods=false) @Import(DiscussionDraftConfiguration.class) static class Fixture {
        @Bean DataSource dataSource(){return new DriverManagerDataSource("jdbc:h2:mem:configuration","sa","");}
        @Bean ProjectAccessPort access(){return mock(ProjectAccessPort.class);}
        @Bean com.yunect.devflow.workitem.internal.JdbcWorkItemService workItems(){return mock(com.yunect.devflow.workitem.internal.JdbcWorkItemService.class);}
    }
}
