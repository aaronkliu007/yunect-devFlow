package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.tenant.api.RegisterTenantCommand;
import com.yunect.devflow.tenant.api.TenantRegistryAdminPort;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.client.MockRestServiceServer;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.model.ModelResult;
import org.yunect.foundation.model.TextModel;
import org.yunect.foundation.oidc.TrustedOidcTransport;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Explicitly opt-in local-only browser integration harness; never a production identity service. */
@EnabledIfEnvironmentVariable(named = "DEVFLOW_LOCAL_FULL_STACK", matches = "1")
class LocalFullStackHarness {
    private static final String ISSUER = "http://127.0.0.1:8080";
    private static final String MOCK_JWKS = "https://identity.example.test/jwks";
    static String jwks;

    @TestConfiguration(proxyBeanMethods = false)
    @Profile("local-full-stack")
    static class TestPorts {
        @Bean(destroyMethod = "close") TrustedOidcTransport localOnlyTransport() {
            var transport = new TrustedOidcTransport(Map.of(URI.create("https://identity.example.test"), List.of()), Map.of(), host -> {
                try { return new java.net.InetAddress[]{java.net.InetAddress.getByAddress(new byte[]{8, 8, 8, 8})}; }
                catch (java.net.UnknownHostException exception) { throw new IllegalStateException(exception); }
            });
            MockRestServiceServer.bindTo(transport.restTemplate()).build()
                    .expect(org.springframework.test.web.client.ExpectedCount.manyTimes(), requestTo(MOCK_JWKS))
                    .andRespond(withSuccess(jwks, MediaType.APPLICATION_JSON));
            return transport;
        }
        @Bean @ConditionalOnProperty(name = "devflow.local.mock-model.enabled", havingValue = "true")
        TextModel localOnlyModel() { return (system, input) -> new ModelResult("本地模拟建议：补充验收条件与异常处理。"); }
    }

    @Test void serveLocalBrowserTest() throws Exception {
        boolean aiEnabled = !"1".equals(System.getenv("DEVFLOW_LOCAL_NO_AI"));
        var response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(ISSUER + "/jwks")).GET().build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IllegalStateException("start local mock identity service first");
        jwks = response.body();
        try (var mysql = new MySQLContainer("mysql:8.4.13").withDatabaseName("browser_test").withUsername("browser_test").withPassword("test_password")) {
            mysql.start();
            try (var app = new SpringApplicationBuilder(DevFlowApplication.class, TestPorts.class).properties(Map.ofEntries(
                    Map.entry("server.address", "127.0.0.1"), Map.entry("server.port", "8082"),
                    Map.entry("spring.profiles.active", "local-full-stack"), Map.entry("spring.datasource.url", mysql.getJdbcUrl()),
                    Map.entry("spring.datasource.username", mysql.getUsername()), Map.entry("spring.datasource.password", mysql.getPassword()),
                    Map.entry("yun.oidc.mode", "resource-server"), Map.entry("yun.oidc.issuer", ISSUER),
                    Map.entry("yun.oidc.audience", "devflow"), Map.entry("yun.oidc.jwk-set-uri", MOCK_JWKS),
                    Map.entry("devflow.authorization.mode", "database"), Map.entry("devflow.api.enabled", Boolean.toString(aiEnabled)), Map.entry("devflow.work-item.api.enabled", "true"), Map.entry("devflow.project.api.enabled", "true"), Map.entry("devflow.requirement.api.enabled", "true"),
                    Map.entry("devflow.local.mock-model.enabled", Boolean.toString(aiEnabled)),
                    Map.entry("devflow.modules.requirement.enabled", "true"), Map.entry("devflow.modules.personal-workbench.enabled", "true"), Map.entry("devflow.modules.ai-runtime.enabled", Boolean.toString(aiEnabled)))).run()) {
                var tenant = new TenantId("local-demo");
                app.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(tenant, "本地演示"));
                var guestHome = new TenantId("local-guest-home");
                app.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(guestHome, "本地协作中心"));
                var jdbc = new JdbcTemplate(app.getBean(DataSource.class));
                jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", tenant.value(), ISSUER, "local-user", "ACTIVE");
                jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", tenant.value(), ISSUER, "local-member", "ACTIVE");
                jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", guestHome.value(), ISSUER, "local-guest", "ACTIVE");
                jdbc.update("INSERT INTO tenant_administrators VALUES (?,?,?,?)", tenant.value(), ISSUER, "local-user", true);
                jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "local-project", ISSUER, "local-user", "VIEW");
                jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "local-project", ISSUER, "local-user", "EDIT_REQUIREMENT");
                jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "local-project", ISSUER, "local-user", "CREATE_WORK_ITEM");
                jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "local-project", ISSUER, "local-user", "UPDATE_WORK_ITEM");
                if ("1".equals(System.getenv("DEVFLOW_LOCAL_ITEM_FIXTURES"))) {
                    jdbc.update("INSERT INTO work_items (id,tenant_id,project_id,title,original_title,creator_issuer,creator_subject,item_type,created_at) VALUES (?,?,?,?,?,?,?,?,?)", java.util.UUID.randomUUID().toString(), tenant.value(), "local-project", "早期测试缺陷", "早期测试缺陷", ISSUER, "local-user", "DEFECT", java.sql.Timestamp.valueOf("2026-01-01 00:00:00"));
                    for (int n = 1; n <= 105; n++) {
                        String title = "本地任务 " + n;
                        jdbc.update("INSERT INTO work_items (id,tenant_id,project_id,title,original_title,creator_issuer,creator_subject,item_type,created_at) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", java.util.UUID.randomUUID().toString(), tenant.value(), "local-project", title, title, ISSUER, "local-user", "TASK");
                    }
                }
                if ("1".equals(System.getenv("DEVFLOW_LOCAL_COMMENT_FIXTURES"))) {
                    String itemId = "00000000-0000-0000-0000-000000000001";
                    jdbc.update("INSERT INTO work_items (id,tenant_id,project_id,title,original_title,creator_issuer,creator_subject,item_type,created_at) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", itemId, tenant.value(), "local-project", "本地评论分页验证", "本地评论分页验证", ISSUER, "local-user", "TASK");
                    for (int n = 1; n <= 51; n++) {
                        jdbc.update("INSERT INTO work_item_comments VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", tenant.value(), "local-project", itemId, java.util.UUID.randomUUID().toString(), "本地测试评论 " + n, ISSUER, "local-user");
                    }
                }
                System.out.println("LOCAL_FULL_STACK_READY localhost:8082; temporary MySQL and mock identity only");
                new CountDownLatch(1).await(4, TimeUnit.MINUTES);
            }
        }
    }
}
