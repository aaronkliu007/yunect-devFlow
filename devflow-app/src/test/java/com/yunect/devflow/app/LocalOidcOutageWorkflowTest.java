package com.yunect.devflow.app;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.local.LocalAccountBootstrap;
import com.yunect.devflow.security.local.LocalAccountStore;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import com.yunect.devflow.testlocal.LocalOidcCompositionTest;
import java.net.InetAddress;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.oidc.TrustedOidcTransport;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
class LocalOidcOutageWorkflowTest {
    private static final String ISSUER = "https://identity.example.test";
    @Container private static final MySQLContainer DB = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("oidc_outage").withUsername("oidc_outage").withPassword("temporary_test_password");

    @Test void unavailableOidcDoesNotBlockLocalWorkOrAuthenticateExternalTokens() {
        var calls = new AtomicInteger();
        new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class)
                .withBean(TrustedOidcTransport.class, () -> {
                    try {
                        var transport = new TrustedOidcTransport(Map.of(URI.create(ISSUER), List.of()), Map.of(),
                                host -> { try { return new InetAddress[]{InetAddress.getByName("8.8.8.8")}; } catch (Exception e) { throw new IllegalStateException(e); } });
                        MockRestServiceServer.bindTo(transport.restTemplate()).build()
                                .expect(manyTimes(), requestTo(ISSUER + "/oauth2/jwks"))
                                .andRespond(request -> { calls.incrementAndGet(); return withServerError().createResponse(request); });
                        return transport;
                    } catch (Exception e) { throw new IllegalStateException(e); }
                })
                .withPropertyValues("spring.datasource.url=" + DB.getJdbcUrl(), "spring.datasource.username=" + DB.getUsername(),
                        "spring.datasource.password=" + DB.getPassword(), "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
                        "devflow.local-auth.enabled=true", "yun.oidc.mode=resource-server", "yun.oidc.external-security-chain=true",
                        "yun.oidc.issuer=" + ISSUER, "yun.oidc.audience=devflow", "yun.oidc.jwk-set-uri=" + ISSUER + "/oauth2/jwks",
                        "devflow.identity.live-check.enabled=true", "devflow.identity.introspection-uri=" + ISSUER + "/introspect",
                        "devflow.identity.introspection-client-id=test-client", "devflow.identity.introspection-client-secret=test-secret",
                        "devflow.authorization.mode=database", "devflow.project.api.enabled=true", "devflow.work-item.api.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var source = context.getBean(DataSource.class);
                    var id = UUID.randomUUID();
                    new LocalAccountBootstrap(source, new LocalAccountStore(source, new Pbkdf2PasswordHasher()))
                            .createFirst(id, "local-user", "DevFlow-test-2026".toCharArray());
                    new JdbcTenantBootstrap(source).createFirst(new TenantId("team"), "Team", new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER, id.toString(), true));
                    var mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(context.getBean(IdentityAvailabilityFilter.class))
                            .apply(SecurityMockMvcConfigurers.springSecurity()).build();
                    var login = mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"local-user\",\"password\":\"DevFlow-test-2026\"}"))
                            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                    String token = com.jayway.jsonpath.JsonPath.read(login, "$.token");
                    mvc.perform(post("/api/v1/tenants/team/projects").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"projectId\":\"p\",\"name\":\"Project\"}"))
                            .andExpect(status().isOk());
                    assertThat(calls.get()).isZero();
                    var external = LocalOidcCompositionTest.Web.token("devflow", ISSUER);
                    mvc.perform(get("/api/v1/tenants/team/projects/p/summary").header("Authorization", "Bearer " + external))
                            .andExpect(status().isServiceUnavailable());
                    assertThat(calls.get()).isPositive();
                    var task = UUID.randomUUID();
                    mvc.perform(post("/api/v1/tenants/team/projects/p/work-items").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"" + task + "\",\"title\":\"Local work\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(get("/api/v1/tenants/team/projects/p/work-items/" + task).header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk());
                });
    }
}
