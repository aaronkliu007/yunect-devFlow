package com.yunect.devflow.app;

import com.yunect.devflow.project.internal.ProjectSchemaMigrator;
import com.yunect.devflow.test.internal.TestManagementSchemaMigrator;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.local.*;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import java.sql.DriverManager;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers class IsolatedReleaseTestPlansWorkflowTest {
 private static final String PASSWORD="test_password";
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("control_db").withUsername("control_db").withPassword(PASSWORD);
 private static DriverManagerDataSource source(String schema,String user) { return new DriverManagerDataSource(DB.getJdbcUrl().replace("/control_db","/"+schema),user,PASSWORD); }
 @Test void localIsolationRoutesReleasePlansAcrossIndependentModuleStores() throws Exception {
  ControlSchemaMigration.run(Map.of("DEVFLOW_DATA_ISOLATION_MODE","tenant-module","SPRING_DATASOURCE_URL",DB.getJdbcUrl(),"SPRING_DATASOURCE_USERNAME",DB.getUsername(),"SPRING_DATASOURCE_PASSWORD",PASSWORD));
  for(String schema:new String[]{"release_project","release_test"}) {
   try(var conn=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=conn.createStatement()) {
    sql.execute("CREATE DATABASE `"+schema+"`"); sql.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY '"+PASSWORD+"'"); sql.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+schema+"`.* TO '"+schema+"'@'%'");
   }
   if(schema.equals("release_project")) ProjectSchemaMigrator.migrate(source(schema,"root")); else TestManagementSchemaMigrator.migrate(source(schema,"root"));
  }
  var tenant=new TenantId("team");var project=source("release_project","release_project");var tests=source("release_test","release_test");
  var resources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(new TenantModuleDataSources.Key(tenant,"project"),project,new TenantModuleDataSources.Key(tenant,"test-management"),tests));
  new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class).withBean(TenantModuleDataSources.class,()->resources)
   .withPropertyValues("spring.profiles.active=isolation-dev","server.address=127.0.0.1","spring.datasource.url="+DB.getJdbcUrl(),"spring.datasource.username="+DB.getUsername(),"spring.datasource.password="+PASSWORD,"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver", "devflow.data-isolation.mode=tenant-module","devflow.local-auth.enabled=true","yun.oidc.mode=off","devflow.authorization.mode=database","devflow.project.api.enabled=true","devflow.modules.test-management.enabled=true")
   .run(context->{
    assertThat(context).hasNotFailed();var source=context.getBean(DataSource.class);var user=UUID.randomUUID();
    new LocalAccountBootstrap(source,new LocalAccountStore(source,new Pbkdf2PasswordHasher())).createFirst(user,"release-owner","DevFlow-test-2026".toCharArray());
    new JdbcTenantBootstrap(source).createFirst(tenant,"Team",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,user.toString(),true));
    var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    var login=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"release-owner\",\"password\":\"DevFlow-test-2026\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String token=com.jayway.jsonpath.JsonPath.read(login,"$.token");String root="/api/v1/tenants/team/projects/p";var version=UUID.randomUUID();var plan=UUID.randomUUID();
    mvc.perform(post("/api/v1/tenants/team/projects").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"projectId\":\"p\",\"name\":\"Project\"}")).andExpect(status().isOk());
    mvc.perform(post(root+"/versions").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+version+"\",\"name\":\"v1\"}")).andExpect(status().isOk());
    mvc.perform(post(root+"/test-cases/plans").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+plan+"\",\"title\":\"Regression\"}")).andExpect(status().isOk());
    String links=root+"/versions/"+version+"/test-plans";
    mvc.perform(put(links+"/"+plan).header("Authorization","Bearer "+token)).andExpect(status().isOk());
    mvc.perform(get(links).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].id").value(plan.toString()));
    String cases=root+"/test-cases";var caseId=UUID.randomUUID();
    mvc.perform(post(cases).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+caseId+"\",\"title\":\"Case\",\"steps\":\"steps\",\"expected\":\"expected\"}")).andExpect(status().isOk());
    mvc.perform(post(cases+"/plans/"+plan+"/cases").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"caseId\":\""+caseId+"\",\"caseVersion\":1,\"expectedVersion\":1}")).andExpect(status().isOk());
    mvc.perform(post(cases+"/plans/"+plan+"/dispatch").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedVersion\":2,\"assigneeIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"assigneeSubject\":\""+user+"\"}")).andExpect(status().isOk());
    var assignmentResponse=mvc.perform(get(cases+"/plans/"+plan+"/assignments/page").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String assignment=com.jayway.jsonpath.JsonPath.read(assignmentResponse,"$.result.items[0].id");
    mvc.perform(post(cases+"/assignments/"+assignment+"/execute").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+UUID.randomUUID()+"\",\"result\":\"FAIL\",\"notes\":\"Failed\"}")).andExpect(status().isOk());
    mvc.perform(get(cases+"/plans/"+plan+"/execution-summary").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.failed").value(1)).andExpect(jsonPath("$.result.passed").value(0));
    assertThat(new JdbcTemplate(project).queryForObject("SELECT COUNT(*) FROM project_delivery_versions WHERE id=?",Integer.class,version.toString())).isEqualTo(1);
    assertThat(new JdbcTemplate(tests).queryForObject("SELECT COUNT(*) FROM test_release_plan_links WHERE plan_id=? AND version_id=?",Integer.class,plan.toString(),version.toString())).isEqualTo(1);
    assertThatExceptionOfType(java.sql.SQLException.class).isThrownBy(()->{ try(var connection=project.getConnection();var stmt=connection.createStatement()) { stmt.executeQuery("SELECT COUNT(*) FROM release_test.test_release_plan_links"); } }).satisfies(error->assertThat(error.getErrorCode()).isEqualTo(1142));
    assertThatExceptionOfType(java.sql.SQLException.class).isThrownBy(()->{ try(var connection=tests.getConnection();var stmt=connection.createStatement()) { stmt.executeQuery("SELECT COUNT(*) FROM release_project.project_delivery_versions"); } }).satisfies(error->assertThat(error.getErrorCode()).isEqualTo(1142));
    mvc.perform(delete(links+"/"+plan).header("Authorization","Bearer "+token)).andExpect(status().isOk());
   });
 }
}
