package com.yunect.devflow.app;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import com.yunect.devflow.workitem.internal.InMemoryWorkItemCommandService;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.project.internal.JdbcProjectAccessService;
import com.yunect.devflow.tenant.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import javax.sql.DataSource;
import com.yunect.devflow.ai.internal.AiRunService;
import com.yunect.devflow.ai.internal.JdbcAiRunStore;
import com.yunect.devflow.ai.internal.AiRunProcessor;
import org.yunect.foundation.model.ModelResult;
import com.yunect.devflow.ai.api.*;
import com.yunect.devflow.requirement.internal.RequirementService;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
class DevFlowApplicationTest {

    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("devflow_app")
            .withUsername("devflow_app")
            .withPassword("devflow_test_password");

    @Test
    void databaseProjectAccessUsesCurrentTenantMembership() {
        contextRunner().withPropertyValues("devflow.authorization.mode=database")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(JdbcProjectAccessService.class);
                    assertThat(context).doesNotHaveBean(InMemoryProjectAccessService.class);
                    var tenants = context.getBean(TenantRegistryAdminPort.class);
                    var tenantId = new TenantId("db-test");
                    tenants.register(new RegisterTenantCommand(tenantId, "研发中心"));
                    var jdbc = new JdbcTemplate(context.getBean(DataSource.class));
                    jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", tenantId.value(), "issuer", "alice", "ACTIVE");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenantId.value(), "p", "issuer", "alice", "VIEW");
                    var auth = context.getBean(ProjectAccessPort.class);
                    var subject = new SubjectRef("issuer", "alice", true);
                    var request = new TrustedRequestContext(subject, tenantId, "r");
                    var project = new ProjectRef(tenantId, "p");
                    auth.requireAccess(request, project, ProjectAction.VIEW);
                    jdbc.update("UPDATE tenant_memberships SET status='SUSPENDED' WHERE tenant_id=?", tenantId.value());
                    org.assertj.core.api.Assertions.assertThatThrownBy(() -> auth.requireAccess(request, project, ProjectAction.VIEW))
                            .isInstanceOf(ProjectAccessDeniedException.class);
                });
    }

    @Test
    void aiRuntimeIsDisabledByDefault() {
        contextRunner().run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(AiRunService.class);
            assertThat(context.getBean(AssemblyStatus.class).modules()).doesNotContain("ai-runtime");
        });
    }

    @Test
    void enablingAiRuntimeCreatesStoreAndService() {
        contextRunner().withPropertyValues("devflow.modules.ai-runtime.enabled=true", "devflow.modules.requirement.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(JdbcAiRunStore.class);
                    assertThat(context).hasSingleBean(AiRunService.class);
                    assertThat(context.getBean(AssemblyStatus.class).modules()).contains("ai-runtime");
                    var access = context.getBean(InMemoryProjectAccessService.class);
                    var actor = new SubjectRef("issuer", "alice", true);
                    var requestContext = new TrustedRequestContext(actor, new TenantId("a"), "req");
                    var project = new ProjectRef(new TenantId("a"), "project");
                    access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT));
                    var requirement = context.getBean(RequirementService.class).create(requestContext, UUID.randomUUID(), project, "标题", "内容");
                    var request = new AiRunRequest(project, "requirements-check", List.of(new SourceReference("requirement", requirement.id().toString(), "1")));
                    var run = context.getBean(AiRunService.class).create(requestContext, request);
                    assertThat(run.status()).isEqualTo(AiRunStatus.PENDING);
                    var store = context.getBean(JdbcAiRunStore.class);
                    var processor = new AiRunProcessor(context.getBean(AiRunService.class), store, context.getBean(SourceContentPort.class),
                            (instruction, input) -> {
                                assertThat(input).contains("标题", "内容");
                                return new ModelResult("建议草稿");
                            });
                    assertThat(processor.execute(requestContext, run.id())).isTrue();
                    assertThat(context.getBean(AiRunService.class).findResult(requestContext, run.id())).contains("建议草稿");
                    var source = context.getBean(SourceContentPort.class).read(requestContext, project, request.sources().get(0));
                    assertThat(source.title()).isEqualTo("标题");
                    assertThat(source.content()).isEqualTo("内容");
                    var bad = new AiRunRequest(project, "requirements-check", List.of(new SourceReference("requirement", requirement.id().toString(), "999")));
                    org.assertj.core.api.Assertions.assertThatThrownBy(() -> context.getBean(AiRunService.class).create(requestContext, bad)).isInstanceOf(RuntimeException.class);
                    access.revoke(actor, project);
                    org.assertj.core.api.Assertions.assertThatThrownBy(() -> context.getBean(AiRunService.class).find(requestContext, run.id()))
                            .isInstanceOf(ProjectAccessDeniedException.class);
                    org.assertj.core.api.Assertions.assertThatThrownBy(() -> context.getBean(AiRunService.class).findResult(requestContext, run.id()))
                            .isInstanceOf(ProjectAccessDeniedException.class);
                });
    }

    @Test
    void aiRuntimeRequiresProjectModule() {
        contextRunner().withPropertyValues("devflow.modules.ai-runtime.enabled=true", "devflow.modules.project.enabled=false", "devflow.modules.work-item.enabled=false")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void startsWithRequiredFoundationAndEnabledBusinessModules() {
        contextRunner().run(context -> {
            assertThat(context).hasNotFailed();

            var mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
            mockMvc.perform(get("/api/v1/system/assembly"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.result.productVersion").value("1.0.0-SNAPSHOT"))
                    .andExpect(jsonPath("$.result.modules[0]").value("module-management"))
                    .andExpect(jsonPath("$.result.modules[4]").value("work-item"));
        });
    }

    @Test
    void rejectsDisabledFoundationModule() {
        contextRunner()
                .withPropertyValues("devflow.modules.security.enabled=false")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void disabledOptionalModuleIsNotExposed() {
        contextRunner()
                .withPropertyValues("devflow.modules.work-item.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(AssemblyStatus.class).modules())
                            .contains("project")
                            .doesNotContain("work-item");
                    assertThat(context).doesNotHaveBean(InMemoryWorkItemCommandService.class);
                    assertThat(context).doesNotHaveBean(com.yunect.devflow.time.internal.JdbcTimeEntryService.class);
                    assertThat(context).doesNotHaveBean(TimeEntryController.class);
                });
    }

    @Test
    void disabledProjectAndWorkItemDoNotCreateServices() {
        contextRunner().withPropertyValues("devflow.modules.project.enabled=false", "devflow.modules.work-item.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(InMemoryProjectAccessService.class);
                    assertThat(context).doesNotHaveBean(InMemoryWorkItemCommandService.class);
                });
    }

    private static WebApplicationContextRunner contextRunner() {
        return new WebApplicationContextRunner()
                .withUserConfiguration(DevFlowApplication.class)
                .withPropertyValues(
                        "spring.datasource.url=" + MYSQL.getJdbcUrl(),
                        "spring.datasource.username=" + MYSQL.getUsername(),
                        "spring.datasource.password=" + MYSQL.getPassword(),
                        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
                        "spring.flyway.locations=classpath:db/migration/tenant");
    }
}
