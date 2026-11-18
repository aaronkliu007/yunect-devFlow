package com.yunect.devflow.app;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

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
