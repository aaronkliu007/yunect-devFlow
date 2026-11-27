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
        boolean testingFixtures = "1".equals(System.getenv("DEVFLOW_LOCAL_TEST_FIXTURES"));
        boolean governanceFixtures = "1".equals(System.getenv("DEVFLOW_LOCAL_GOVERNANCE_FIXTURES"));
        boolean gitlabSmoke = "1".equals(System.getenv("DEVFLOW_LOCAL_GITLAB_SMOKE"));
        if (gitlabSmoke && !governanceFixtures) throw new IllegalStateException("GitLab smoke requires governance fixtures");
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
                    Map.entry("devflow.modules.requirement.enabled", "true"), Map.entry("devflow.modules.personal-workbench.enabled", "true"), Map.entry("devflow.modules.test-management.enabled", Boolean.toString(testingFixtures)), Map.entry("devflow.modules.ai-runtime.enabled", Boolean.toString(aiEnabled)),
                    Map.entry("devflow.modules.time.enabled", Boolean.toString(governanceFixtures)), Map.entry("devflow.modules.weekly.enabled", Boolean.toString(governanceFixtures)), Map.entry("devflow.modules.baseline.enabled", Boolean.toString(governanceFixtures)), Map.entry("devflow.modules.release.enabled", Boolean.toString(governanceFixtures)),
                    Map.entry("devflow.modules.capacity.enabled", Boolean.toString(governanceFixtures)), Map.entry("devflow.capacity.snapshot.enabled", Boolean.toString(governanceFixtures)),
                    Map.entry("devflow.modules.code-reference.enabled", Boolean.toString(gitlabSmoke)), Map.entry("devflow.gitlab.webhook.enabled", Boolean.toString(gitlabSmoke)),
                    Map.entry("devflow.capacity.snapshot.zone", "Asia/Shanghai"), Map.entry("devflow.capacity.snapshot.start", "00:00"), Map.entry("devflow.capacity.snapshot.duration", "PT24H"),
                    Map.entry("devflow.weekly.zone", "Asia/Shanghai"), Map.entry("devflow.weekly.capture.start", "00:00"), Map.entry("devflow.weekly.capture.duration", "P7D"), Map.entry("devflow.weekly.generation.start", "00:00"), Map.entry("devflow.weekly.generation.duration", "P7D"))).run()) {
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
                if (governanceFixtures) {
                    var actor = new com.yunect.devflow.security.api.SubjectRef(ISSUER, "local-user", true);
                    var context = new com.yunect.devflow.security.api.TrustedRequestContext(actor, tenant, "local-governance-fixture");
                    var project = new com.yunect.devflow.project.api.ProjectRef(tenant, "governance-demo");
                    app.getBean(com.yunect.devflow.project.api.ProjectDirectoryPort.class).create(context, project, "交付治理演示项目");
                    for (var action : List.of("VIEW_PROJECT_BASELINE", "MANAGE_PROJECT_BASELINE")) jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), project.localId(), ISSUER, "local-user", action);
                    app.getBean(com.yunect.devflow.baseline.internal.JdbcProjectBaseline.class).create(context, project, java.util.UUID.randomUUID(), new java.math.BigDecimal("100.00"), "本地演示审批", "合成数据");
                    app.getBean(com.yunect.devflow.weekly.internal.JdbcWeeklyPolicy.class).save(context, project, 0, true, ISSUER, "local-user");
                    var week = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)).minusWeeks(1);
                    app.getBean(com.yunect.devflow.weekly.internal.JdbcWeeklySnapshot.class).capture(context, project, week);
                    app.getBean(com.yunect.devflow.weekly.internal.JdbcWeeklyReport.class).generate(context, project, week);
                    jdbc.update("INSERT IGNORE INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), project.localId(), ISSUER, "local-user", "VIEW_PROJECT_TIME");
                    var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
                    var plans = app.getBean(com.yunect.devflow.capacity.api.ProjectCapacityPlanPort.class);
                    for (var date : List.of(today.minusDays(1), today)) {
                        plans.save(context, project, actor, date, java.util.UUID.randomUUID(), 0, new java.math.BigDecimal("4.00"), "本地演示计划");
                    }
                    app.getBean(com.yunect.devflow.capacity.api.PersonalCapacityRecordPort.class).save(actor, today, java.util.UUID.randomUUID(), 0, new java.math.BigDecimal("8.00"), java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, "本地自填演示");
                    var snapshot = app.getBean(com.yunect.devflow.capacity.api.ProjectCapacitySnapshotPort.class).capture(context, project, today.minusDays(1));
                    if (snapshot.members().isEmpty()) throw new IllegalStateException("capacity demo snapshot is empty");
                    if (gitlabSmoke) {
                        var repository=app.getBean(com.yunect.devflow.code.api.ProjectRepositoryPort.class).add(context,project,java.util.UUID.randomUUID(),"本地模拟仓库","https://git.example.test/team/repo");
                        var issued=app.getBean(com.yunect.devflow.code.internal.GitLabBindingService.class).create(context,project,repository.id(),123L);
                        var endpoint=URI.create("http://127.0.0.1:8082/hooks/gitlab/"+issued.binding().id());
                        String payload="{\"object_kind\":\"push\",\"project_id\":123,\"project\":{\"web_url\":\"https://git.example.test/team/repo\"},\"ref\":\"refs/heads/main\",\"total_commits_count\":0,\"commits\":[]}";
                        var client=HttpClient.newHttpClient();
                        var hook=HttpRequest.newBuilder(endpoint).header("Content-Type","application/json").header("X-Gitlab-Event","Push Hook").header("Idempotency-Key","local-smoke").header("X-Gitlab-Token",issued.secret()).POST(HttpRequest.BodyPublishers.ofString(payload)).build();
                        if(client.send(hook,HttpResponse.BodyHandlers.discarding()).statusCode()!=200)throw new IllegalStateException("GitLab webhook smoke failed");
                        var bad=HttpRequest.newBuilder(endpoint).header("X-Gitlab-Token","bad").POST(HttpRequest.BodyPublishers.noBody()).build();
                        if(client.send(bad,HttpResponse.BodyHandlers.discarding()).statusCode()!=403)throw new IllegalStateException("GitLab webhook authentication smoke failed");
                        var protectedUrl=URI.create("http://127.0.0.1:8082/api/v1/tenants/local-demo/projects/governance-demo/repositories");
                        int protectedStatus=client.send(HttpRequest.newBuilder(protectedUrl).GET().build(),HttpResponse.BodyHandlers.discarding()).statusCode();
                        if(protectedStatus!=401 && protectedStatus!=403)throw new IllegalStateException("OIDC protection smoke failed");
                        System.out.println("LOCAL_GITLAB_WEBHOOK_SMOKE_OK");
                    }
                }
                if (testingFixtures) {
                    var actor = new com.yunect.devflow.security.api.SubjectRef(ISSUER, "local-user", true);
                    var context = new com.yunect.devflow.security.api.TrustedRequestContext(actor, tenant, "local-test-fixture");
                    var project = new com.yunect.devflow.project.api.ProjectRef(tenant, "testing-demo");
                    app.getBean(com.yunect.devflow.project.api.ProjectDirectoryPort.class).create(context, project, "测试闭环演示项目");
                    var tests = app.getBean(com.yunect.devflow.test.internal.TestManagementService.class);
                    var caseId = java.util.UUID.randomUUID();
                    tests.create(context, project, caseId, "用户登录验证", "使用有效账号登录", "进入工作台", null, null);
                    tests.assign(context, project, caseId, java.util.UUID.randomUUID(), 1, actor, null);
                }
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
                if (!"1".equals(System.getenv("DEVFLOW_LOCAL_QUICK_SMOKE"))) {
                    var rawMinutes = System.getenv().getOrDefault("DEVFLOW_LOCAL_DURATION_MINUTES", "4");
                    int minutes = Integer.parseInt(rawMinutes);
                    if (minutes < 1 || minutes > 1440) throw new IllegalArgumentException("local duration must be 1 to 1440 minutes");
                    new CountDownLatch(1).await(minutes, TimeUnit.MINUTES);
                }
            }
        }
    }
}
