package com.yunect.devflow.app;

import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.local.*;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.junit.jupiter.api.Assertions.*;

/** Independent servlet server and MySQL for local browser acceptance only. */
@EnabledIfSystemProperty(named="devflow.msgflow-browser-harness",matches="true")
class MsgFlowBrowserHarnessTest {
 @Test void serveUntilBrowserFinishes() throws Exception {
  Path dir=Path.of(System.getenv("MSGFLOW_CROSS_DIR"));var meta=tools.jackson.databind.json.JsonMapper.shared().readTree(Files.readString(dir.resolve("ready.json")));
  URI msgflow=URI.create(meta.get("origin").asString());String key=meta.get("key").asString();
  try(var mysql=new MySQLContainer("mysql:8.4.13").withDatabaseName("browser_cross").withUsername("browser_cross").withPassword("temporary_test_password")){
   mysql.start();
   try(var app=new SpringApplicationBuilder(DevFlowApplication.class).run("--server.address=127.0.0.1","--server.port=0","--spring.main.banner-mode=off",
    "--spring.datasource.url="+mysql.getJdbcUrl(),"--spring.datasource.username="+mysql.getUsername(),"--spring.datasource.password="+mysql.getPassword(),"--spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
    "--devflow.local-auth.enabled=true","--yun.oidc.mode=off","--devflow.authorization.mode=database","--devflow.project.api.enabled=true","--devflow.work-item.api.enabled=true",
    "--devflow.msgflow.open-api.enabled=true","--devflow.msgflow.open-api.origin="+msgflow,"--devflow.msgflow.open-api.key="+key,"--devflow.msgflow.open-api.networks="+msgflow.getHost()+"/32")){
    var source=app.getBean(DataSource.class);var id=UUID.randomUUID();
    new LocalAccountBootstrap(source,new LocalAccountStore(source,new Pbkdf2PasswordHasher())).createFirst(id,"dev-user","temporary-password-123".toCharArray());
    new JdbcTenantBootstrap(source).createFirst(new TenantId("dev-tenant"),"测试团队",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true));
    var origin=URI.create("http://127.0.0.1:"+app.getEnvironment().getRequiredProperty("local.server.port",Integer.class));var client=HttpClient.newHttpClient();
    var login=HttpRequest.newBuilder(origin.resolve("/api/local-auth/login")).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString("{\"username\":\"dev-user\",\"password\":\"temporary-password-123\"}")).build();
    var response=client.send(login,HttpResponse.BodyHandlers.ofString());assertEquals(200,response.statusCode());
    var token=tools.jackson.databind.json.JsonMapper.shared().readTree(response.body()).get("token").asString();
    var project=HttpRequest.newBuilder(origin.resolve("/api/v1/tenants/dev-tenant/projects")).header("Authorization","Bearer "+token).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString("{\"projectId\":\"project\",\"name\":\"协同测试项目\"}")).build();
    assertEquals(200,client.send(project,HttpResponse.BodyHandlers.discarding()).statusCode());
    if ("true".equals(System.getenv("MSGFLOW_TEST_GROUP_HANDOFF"))) {
     var store=new LocalAccountStore(source,new Pbkdf2PasswordHasher());var jdbc=new JdbcTemplate(source);
     var reader=UUID.randomUUID();var outsider=UUID.randomUUID();
     store.create(reader,"dev-reader","temporary-password-123".toCharArray());
     store.create(outsider,"dev-no-access","temporary-password-123".toCharArray());
     for(var member:List.of(reader,outsider))jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)","dev-tenant",LocalSecurityConfiguration.LOCAL_ISSUER,member.toString(),"ACTIVE");
     jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)","dev-tenant","project",LocalSecurityConfiguration.LOCAL_ISSUER,reader.toString(),"VIEW");
    }
    Files.writeString(dir.resolve("dev-ready.tmp"),tools.jackson.databind.json.JsonMapper.shared().writeValueAsString(Map.of("origin",origin.toString())),StandardOpenOption.CREATE_NEW);
    Files.move(dir.resolve("dev-ready.tmp"),dir.resolve("dev-ready.json"),StandardCopyOption.ATOMIC_MOVE);
    long deadline=System.nanoTime()+Duration.ofMinutes(8).toNanos();while(!Files.exists(dir.resolve("dev-done"))&&System.nanoTime()<deadline)Thread.sleep(200);
    assertTrue(Files.exists(dir.resolve("dev-done")),"browser did not finish");
   }
  }
 }
}
