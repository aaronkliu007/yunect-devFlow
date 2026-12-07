package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.local.LocalAccountStore;
import com.yunect.devflow.tenant.api.RegisterTenantCommand;
import com.yunect.devflow.tenant.api.TenantRegistryAdminPort;
import java.nio.file.*;
import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real msgFlow HTTPS and DevFlow project/work-item databases; test-only guard bypass. */
@EnabledIfSystemProperty(named="devflow.msgflow-isolated-cross-test",matches="true")
class MsgFlowIsolatedHandoffTest {
 @Test void localUserCreatesAndRecoversWorkItemAcrossProducts() throws Exception {
  var meta=tools.jackson.databind.json.JsonMapper.shared().readTree(Files.readString(Path.of(System.getenv("MSGFLOW_CROSS_DIR"),"ready.json")));
  var origin=java.net.URI.create(meta.get("origin").asString());String grant=meta.get("grant").asString(),secret=meta.get("secret").asString(),key=meta.get("key").asString();
  String newGrant=meta.get("newGrant").asString(),newSecret=meta.get("newSecret").asString();
  try(var mysql=new MySQLContainer("mysql:8.4.13").withDatabaseName("cross_open_api").withUsername("cross_open_api").withPassword("temporary_test_password")){
   mysql.start();
   String password="temporary_test_password";
   for(String schema:List.of("crossproject","crosswork")){
    try(var admin=java.sql.DriverManager.getConnection(mysql.getJdbcUrl(),"root",password);var sql=admin.createStatement()){
     sql.execute("CREATE DATABASE `"+schema+"`");sql.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY '"+password+"'");
     sql.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+schema+"`.* TO '"+schema+"'@'%'");
    }
    var migration=new org.springframework.jdbc.datasource.DriverManagerDataSource(mysql.getJdbcUrl().replace("/cross_open_api","/"+schema),"root",password);
    if(schema.equals("crossproject"))com.yunect.devflow.project.internal.ProjectSchemaMigrator.migrate(migration);
    else com.yunect.devflow.workitem.internal.WorkItemSchemaMigrator.migrate(migration);
   }
   var projectStore=new org.springframework.jdbc.datasource.DriverManagerDataSource(mysql.getJdbcUrl().replace("/cross_open_api","/crossproject"),"crossproject",password);
   var workStore=new org.springframework.jdbc.datasource.DriverManagerDataSource(mysql.getJdbcUrl().replace("/cross_open_api","/crosswork"),"crosswork",password);
   try(var connection=workStore.getConnection();var sql=connection.createStatement()){
    org.junit.jupiter.api.Assertions.assertThrows(java.sql.SQLException.class,()->sql.executeQuery("SELECT * FROM crossproject.project_grants"));
   }
   try(var connection=projectStore.getConnection();var sql=connection.createStatement()){
    org.junit.jupiter.api.Assertions.assertThrows(java.sql.SQLException.class,()->sql.executeQuery("SELECT * FROM crosswork.work_items"));
   }
   var devTenant=new TenantId("dev-tenant");var resources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(
     new TenantModuleDataSources.Key(devTenant,"project"),projectStore,new TenantModuleDataSources.Key(devTenant,"work-item"),workStore));
   new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class,TenantModuleCoreWebAssemblyTest.TestOnlyGuardBypass.class)
    .withBean(TenantModuleDataSources.class,()->resources)
    .withPropertyValues("devflow.test.isolated-core-fixture=true","spring.datasource.url="+mysql.getJdbcUrl(),"spring.datasource.username="+mysql.getUsername(),"spring.datasource.password="+mysql.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
      "devflow.data-isolation.mode=tenant-module","devflow.local-auth.enabled=true","yun.oidc.mode=off","devflow.authorization.mode=database","devflow.project.api.enabled=true","devflow.work-item.api.enabled=true",
      "devflow.msgflow.open-api.enabled=true","devflow.msgflow.open-api.origin="+origin,"devflow.msgflow.open-api.key="+key,"devflow.msgflow.open-api.networks="+origin.getHost()+"/32")
    .run(context->{
      assertThat(context).hasNotFailed();var source=context.getBean(DataSource.class);var account=UUID.randomUUID();
      new LocalAccountStore(source,new Pbkdf2PasswordHasher()).create(account,"dev-user","temporary-password-123".toCharArray());
      var tenant=new TenantId("dev-tenant");context.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(tenant,"Team"));
      var baseJdbc=new JdbcTemplate(source);var jdbc=new JdbcTemplate(projectStore);var workJdbc=new JdbcTemplate(workStore);baseJdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",tenant.value(),LocalSecurityConfiguration.LOCAL_ISSUER,account.toString(),"ACTIVE");
      for(var action:List.of("VIEW","CREATE_WORK_ITEM","UPDATE_WORK_ITEM"))jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"project",LocalSecurityConfiguration.LOCAL_ISSUER,account.toString(),action);
      var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
      var login=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"dev-user\",\"password\":\"temporary-password-123\"}"))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
      String token=com.jayway.jsonpath.JsonPath.read(login,"$.token");String path="/api/v1/tenants/dev-tenant/projects/project/msgflow-discussions";
      String preview="{\"id\":\""+grant+"\",\"secret\":\""+secret+"\"}";
      mvc.perform(post(path+"/preview").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(preview))
        .andExpect(status().isOk()).andExpect(jsonPath("$.editableText").value("交接整理内容")).andExpect(jsonPath("$.previews[0]").value("实际讨论内容"));
      var id=UUID.randomUUID();String confirm="{\"grantId\":\""+grant+"\",\"secret\":\""+secret+"\",\"workItemId\":\""+id+"\",\"title\":\"落实讨论\",\"type\":\"TASK\",\"description\":\"最终工作内容\"}";
      Files.createFile(Path.of(System.getenv("MSGFLOW_CROSS_DIR"),"fail-next-completion"));
      mvc.perform(post(path+"/confirm").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(confirm)).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("CREATED_PENDING"));
      mvc.perform(get(path+"/"+id+"/source").header("Authorization","Bearer "+token)).andExpect(status().isNotFound());
      String link="{\"grantId\":\""+newGrant+"\",\"secret\":\""+newSecret+"\",\"workItemId\":\""+id+"\"}";
      jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action='UPDATE_WORK_ITEM'",tenant.value(),"project",LocalSecurityConfiguration.LOCAL_ISSUER,account.toString());
      mvc.perform(post(path+"/link-existing").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(link)).andExpect(status().isForbidden());
      mvc.perform(get(path+"/"+id+"/source").header("Authorization","Bearer "+token)).andExpect(status().isNotFound());
      jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"project",LocalSecurityConfiguration.LOCAL_ISSUER,account.toString(),"UPDATE_WORK_ITEM");
      mvc.perform(post(path+"/link-existing").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(link)).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("LINKED"));
      mvc.perform(post(path+"/link-existing").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(link)).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("LINKED"));
      String other="{\"grantId\":\""+meta.get("conflictGrant").asString()+"\",\"secret\":\""+meta.get("conflictSecret").asString()+"\",\"workItemId\":\""+id+"\"}";
      mvc.perform(post(path+"/link-existing").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(other)).andExpect(status().isConflict());
      assertThat(workJdbc.queryForObject("SELECT count(*) FROM work_items WHERE id=?",Integer.class,id.toString())).isEqualTo(1);
      assertThat(workJdbc.queryForObject("SELECT description FROM work_item_details WHERE item_id=?",String.class,id.toString())).isEqualTo("最终工作内容");
      mvc.perform(get(path+"/"+id+"/source").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.conversationId").value("room")).andExpect(jsonPath("$.messageIds[0]").value("one"));
      jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action='VIEW'",tenant.value(),"project",LocalSecurityConfiguration.LOCAL_ISSUER,account.toString());
      mvc.perform(get(path+"/"+id+"/source").header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
      mvc.perform(post("/api/local-auth/logout").header("Authorization","Bearer "+token)).andExpect(status().isNoContent());
      mvc.perform(post(path+"/preview").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(preview)).andExpect(status().isUnauthorized());
    });
  }
 }
}
