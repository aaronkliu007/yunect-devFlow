package com.yunect.devflow.app;

import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.local.*;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.junit.jupiter.api.Assertions.*;

/** Real HTTP browser fixture with isolated project/work-item stores, never production startup. */
@EnabledIfSystemProperty(named="devflow.msgflow-isolated-browser",matches="true")
class MsgFlowIsolatedBrowserHarnessTest {
 @Test void serveUntilBrowserFinishes() throws Exception {
  Path dir=Path.of(System.getenv("MSGFLOW_CROSS_DIR"));
  var metadata=tools.jackson.databind.json.JsonMapper.shared().readTree(Files.readString(dir.resolve("ready.json")));
  URI msgflow=URI.create(metadata.get("origin").asString());String key=metadata.get("key").asString();
  try(var mysql=new MySQLContainer("mysql:8.4.13").withDatabaseName("browser_isolated").withUsername("browser_isolated").withPassword("temporary_test_password")){
   mysql.start();String password=mysql.getPassword();
   for(String schema:List.of("browserproject","browserwork")){
    try(var admin=java.sql.DriverManager.getConnection(mysql.getJdbcUrl(),"root",password);var sql=admin.createStatement()){
     sql.execute("CREATE DATABASE `"+schema+"`");sql.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY '"+password+"'");
     sql.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+schema+"`.* TO '"+schema+"'@'%'");
    }
    var migration=new DriverManagerDataSource(mysql.getJdbcUrl().replace("/browser_isolated","/"+schema),"root",password);
    if(schema.equals("browserproject"))com.yunect.devflow.project.internal.ProjectSchemaMigrator.migrate(migration);
    else com.yunect.devflow.workitem.internal.WorkItemSchemaMigrator.migrate(migration);
   }
   var projectStore=new DriverManagerDataSource(mysql.getJdbcUrl().replace("/browser_isolated","/browserproject"),"browserproject",password);
   var workStore=new DriverManagerDataSource(mysql.getJdbcUrl().replace("/browser_isolated","/browserwork"),"browserwork",password);
   try(var connection=workStore.getConnection();var sql=connection.createStatement()){assertThrows(java.sql.SQLException.class,()->sql.executeQuery("SELECT * FROM browserproject.project_grants"));}
   try(var connection=projectStore.getConnection();var sql=connection.createStatement()){assertThrows(java.sql.SQLException.class,()->sql.executeQuery("SELECT * FROM browserwork.work_items"));}
   var tenant=new TenantId("dev-tenant");
   var properties=new HashMap<String,Object>();
   properties.put("devflow.data-isolation.max-connections","4");
   for(int i=0;i<2;i++){
    String schema=i==0?"browserproject":"browserwork";
    String prefix="devflow.data-isolation.resources["+i+"].";
    properties.put(prefix+"tenant",tenant.value());
    properties.put(prefix+"module",i==0?"project":"work-item");
    properties.put(prefix+"url",mysql.getJdbcUrl().replace("/browser_isolated","/"+schema));
    properties.put(prefix+"username",schema);
    properties.put(prefix+"password",password);
    properties.put(prefix+"max-pool-size","2");
   }
   properties.put("devflow.test.isolated-core-fixture","true");properties.put("devflow.data-isolation.mode","tenant-module");
   properties.put("spring.datasource.url",mysql.getJdbcUrl());properties.put("spring.datasource.username",mysql.getUsername());properties.put("spring.datasource.password",password);
   properties.put("spring.datasource.driver-class-name","com.mysql.cj.jdbc.Driver");properties.put("server.address","127.0.0.1");properties.put("server.port","0");
   properties.put("devflow.local-auth.enabled","true");properties.put("yun.oidc.mode","off");properties.put("devflow.authorization.mode","database");
   properties.put("devflow.project.api.enabled","true");properties.put("devflow.work-item.api.enabled","true");
   properties.put("devflow.msgflow.open-api.enabled","true");properties.put("devflow.msgflow.open-api.origin",msgflow.toString());
   properties.put("devflow.msgflow.open-api.key",key);properties.put("devflow.msgflow.open-api.networks",msgflow.getHost()+"/32");properties.put("devflow.msgflow.public-origin",msgflow.toString());
   try(var context=new SpringApplicationBuilder(DevFlowApplication.class,TenantModuleCoreWebAssemblyTest.TestOnlyGuardBypass.class)
     .web(WebApplicationType.SERVLET).properties(properties).run()){
    assertNotNull(context.getBean(TenantModuleResourcePools.class));
    int port=((WebServerApplicationContext)context).getWebServer().getPort();var base=context.getBean(javax.sql.DataSource.class);var account=UUID.randomUUID();
    new LocalAccountBootstrap(base,new LocalAccountStore(base,new Pbkdf2PasswordHasher())).createFirst(account,"dev-user","temporary-password-123".toCharArray());
    new JdbcTenantBootstrap(base).createFirst(tenant,"测试团队",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,account.toString(),true));
    var origin=URI.create("http://127.0.0.1:"+port);var client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    var login=HttpRequest.newBuilder(origin.resolve("/api/local-auth/login")).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString("{\"username\":\"dev-user\",\"password\":\"temporary-password-123\"}")).build();
    var response=client.send(login,HttpResponse.BodyHandlers.ofString());assertEquals(200,response.statusCode());
    var token=tools.jackson.databind.json.JsonMapper.shared().readTree(response.body()).get("token").asString();
    var project=HttpRequest.newBuilder(origin.resolve("/api/v1/tenants/dev-tenant/projects")).header("Authorization","Bearer "+token).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString("{\"projectId\":\"project\",\"name\":\"协同测试项目\"}")).build();
    assertEquals(200,client.send(project,HttpResponse.BodyHandlers.discarding()).statusCode());
    var accounts=new LocalAccountStore(base,new Pbkdf2PasswordHasher());var reader=UUID.randomUUID();var outsider=UUID.randomUUID();
    accounts.create(reader,"dev-reader","temporary-password-123".toCharArray());accounts.create(outsider,"dev-no-access","temporary-password-123".toCharArray());
    var baseJdbc=new JdbcTemplate(base);for(var member:List.of(reader,outsider))baseJdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",tenant.value(),LocalSecurityConfiguration.LOCAL_ISSUER,member.toString(),"ACTIVE");
    new JdbcTemplate(projectStore).update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"project",LocalSecurityConfiguration.LOCAL_ISSUER,reader.toString(),"VIEW");
    Files.writeString(dir.resolve("dev-ready.tmp"),tools.jackson.databind.json.JsonMapper.shared().writeValueAsString(Map.of("origin",origin.toString())),StandardOpenOption.CREATE_NEW);
    Files.move(dir.resolve("dev-ready.tmp"),dir.resolve("dev-ready.json"),StandardCopyOption.ATOMIC_MOVE);
    long deadline=System.nanoTime()+Duration.ofMinutes(8).toNanos();while(!Files.exists(dir.resolve("dev-done"))&&System.nanoTime()<deadline)Thread.sleep(200);
    assertTrue(Files.exists(dir.resolve("dev-done")),"browser did not finish");
    assertEquals(1,new JdbcTemplate(projectStore).queryForObject("SELECT count(*) FROM project_catalog WHERE project_id='project'",Integer.class));
    assertEquals(1,new JdbcTemplate(workStore).queryForObject("SELECT count(*) FROM work_items WHERE title='真实链路工作项'",Integer.class));
   }
  }
 }
}
