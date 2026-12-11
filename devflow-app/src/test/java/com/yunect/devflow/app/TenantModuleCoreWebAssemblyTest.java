package com.yunect.devflow.app;

import com.yunect.devflow.project.internal.ProjectSchemaMigrator;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.local.LocalAccountBootstrap;
import com.yunect.devflow.security.local.LocalAccountStore;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import com.yunect.devflow.workitem.internal.WorkItemSchemaMigrator;
import java.sql.DriverManager;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Test fixture bypasses only the startup gate; it does not make isolated mode deployable. */
@Testcontainers
class TenantModuleCoreWebAssemblyTest {
    private static final String PASSWORD="local_test_password";
    @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("corebase").withUsername("corebase").withPassword(PASSWORD);

    @TestConfiguration(proxyBeanMethods=false)
    @ConditionalOnProperty(name="devflow.test.isolated-core-fixture", havingValue="true")
    static class TestOnlyGuardBypass {
        @Bean static BeanDefinitionRegistryPostProcessor removeIsolationGateForFixture() {
            return new BeanDefinitionRegistryPostProcessor() {
                @Override public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) throws BeansException {
                    if(!registry.containsBeanDefinition("validateDataIsolationMode")) throw new IllegalStateException("test fixture did not find the isolation gate");
                    registry.removeBeanDefinition("validateDataIsolationMode");
                }
                @Override public void postProcessBeanFactory(ConfigurableListableBeanFactory factory) throws BeansException { }
            };
        }
    }

    @Test void realApplicationRoutesCoreHttpOperationsToSeparateProjectAndWorkStores() throws Exception {
        ControlSchemaMigration.run(Map.of(
                "DEVFLOW_DATA_ISOLATION_MODE", "tenant-module",
                "SPRING_DATASOURCE_URL", DB.getJdbcUrl(),
                "SPRING_DATASOURCE_USERNAME", DB.getUsername(),
                "SPRING_DATASOURCE_PASSWORD", PASSWORD));
        for(String schema:new String[]{"webproject","webwork"}) {
            try(var admin=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=admin.createStatement()) {
                sql.execute("CREATE DATABASE `"+schema+"`");
                sql.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");
                sql.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+schema+"`.* TO '"+schema+"'@'%'");
            }
            var migration=source(schema,"root");
            if(schema.equals("webproject")) ProjectSchemaMigrator.migrate(migration); else WorkItemSchemaMigrator.migrate(migration);
        }
        var tenant=new TenantId("team");var project=source("webproject","webproject");var work=source("webwork","webwork");
        var sources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(
                new TenantModuleDataSources.Key(tenant,"project"),project,
                new TenantModuleDataSources.Key(tenant,"work-item"),work));
        new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class,TestOnlyGuardBypass.class)
                .withBean(TenantModuleDataSources.class,()->sources)
                .withPropertyValues("devflow.test.isolated-core-fixture=true", "spring.datasource.url="+DB.getJdbcUrl(),"spring.datasource.username="+DB.getUsername(),
                        "spring.datasource.password="+PASSWORD,"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
                        "devflow.data-isolation.mode=tenant-module","devflow.local-auth.enabled=true","yun.oidc.mode=off",
                        "devflow.authorization.mode=database","devflow.project.api.enabled=true","devflow.work-item.api.enabled=true")
                .run(context->{
                    assertThat(context).hasNotFailed();
                    var base=context.getBean(DataSource.class);var account=UUID.randomUUID();
                    new LocalAccountBootstrap(base,new LocalAccountStore(base,new Pbkdf2PasswordHasher()))
                            .createFirst(account,"dev-user","temporary-password-123".toCharArray());
                    new JdbcTenantBootstrap(base).createFirst(tenant,"Team",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,account.toString(),true));
                    var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
                    var login=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"dev-user\",\"password\":\"temporary-password-123\"}"))
                            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                    String token=com.jayway.jsonpath.JsonPath.read(login,"$.token");
                    mvc.perform(post("/api/v1/tenants/team/projects").header("Authorization","Bearer "+token)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"projectId\":\"p\",\"name\":\"交接项目\"}"))
                            .andExpect(status().isOk());
                    var id=UUID.randomUUID();String path="/api/v1/tenants/team/projects/p/work-items";
                    mvc.perform(post(path).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\""+id+"\",\"title\":\"讨论转工作项\",\"type\":\"TASK\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(get(path+"/"+id).header("Authorization","Bearer "+token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.title").value("讨论转工作项"));
                    String transition="{\"expectedVersion\":1,\"status\":\"IN_PROGRESS\",\"requestId\":\""+UUID.randomUUID()+"\"}";
                    for(int attempt=0;attempt<2;attempt++) {
                        mvc.perform(patch(path+"/"+id+"/status").header("Authorization","Bearer "+token)
                                        .contentType(MediaType.APPLICATION_JSON).content(transition))
                                .andExpect(status().isOk()).andExpect(jsonPath("$.result.id.value").value(id.toString()))
                                .andExpect(jsonPath("$.result.status").value("IN_PROGRESS"))
                                .andExpect(jsonPath("$.result.version").value(2));
                    }
                    assertThat(new JdbcTemplate(work).queryForObject("SELECT count(*) FROM work_items WHERE id=?",Integer.class,id.toString())).isEqualTo(1);
                    assertThat(new JdbcTemplate(project).queryForObject("SELECT count(*) FROM project_catalog WHERE project_id='p'",Integer.class)).isEqualTo(1);
                    var assigned=UUID.randomUUID();
                    mvc.perform(post(path).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\""+assigned+"\",\"title\":\"自动排期任务\",\"type\":\"TASK\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(put(path+"/"+assigned+"/assignee").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":1,\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+account+"\"}"))
                            .andExpect(status().isOk());
                    var ackRequest="{\"assignmentVersion\":2,\"requestId\":\""+UUID.randomUUID()+"\"}";
                    for(int attempt=0;attempt<2;attempt++)mvc.perform(post(path+"/"+assigned+"/acknowledgement").header("Authorization","Bearer "+token)
                                    .contentType(MediaType.APPLICATION_JSON).content(ackRequest))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.acknowledged").value(true));
                    var expectedDue=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).plusDays(1);
                    while(expectedDue.getDayOfWeek()==java.time.DayOfWeek.SATURDAY || expectedDue.getDayOfWeek()==java.time.DayOfWeek.SUNDAY)expectedDue=expectedDue.plusDays(1);
                    mvc.perform(get(path+"/"+assigned+"/plan").header("Authorization","Bearer "+token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.plan.dueDate").value(expectedDue.toString()))
                            .andExpect(jsonPath("$.result.version").value(3));
                    mvc.perform(patch(path+"/"+assigned+"/status").header("Authorization","Bearer "+token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":3,\"status\":\"IN_PROGRESS\",\"requestId\":\""+UUID.randomUUID()+"\"}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(4));
                    mvc.perform(get(path+"/"+assigned+"/plan").header("Authorization","Bearer "+token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.plan.dueDate").value(expectedDue.toString()))
                            .andExpect(jsonPath("$.result.version").value(4));
                    mvc.perform(get(path+"/"+id)).andExpect(status().isUnauthorized());
                });
    }
    private static DriverManagerDataSource source(String schema,String username) {
        return new DriverManagerDataSource(DB.getJdbcUrl().replace("/corebase","/"+schema),username,PASSWORD);
    }
}
