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
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.junit.jupiter.api.Assertions.*;

/** Launches the packaged DevFlow process against a disposable MySQL for browser acceptance. */
@EnabledIfSystemProperty(named="devflow.msgflow-browser-harness",matches="true")
class MsgFlowPackagedBrowserHarnessTest {
 @Test void serveUntilBrowserFinishes() throws Exception {
  Path dir=Path.of(System.getenv("MSGFLOW_CROSS_DIR"));var meta=tools.jackson.databind.json.JsonMapper.shared().readTree(Files.readString(dir.resolve("ready.json")));
  URI msgflow=URI.create(meta.get("origin").asString());String key=meta.get("key").asString();
  try(var mysql=new MySQLContainer("mysql:8.4.13").withDatabaseName("browser_cross").withUsername("browser_cross").withPassword("temporary_test_password")){
   mysql.start();
   String executable=Path.of(System.getProperty("java.home"),"bin","java.exe").toString();
   Path jar=Path.of(System.getenv("DEVFLOW_PACKAGED_JAR")).toAbsolutePath();assertTrue(Files.isRegularFile(jar),"packaged DevFlow jar is required");
   int port;try(var socket=new ServerSocket(0,0,InetAddress.getByName("127.0.0.1"))){port=socket.getLocalPort();}
   var builder=new ProcessBuilder(executable,"-Djavax.net.ssl.trustStore="+System.getenv("MSGFLOW_CROSS_KEYSTORE"),"-Djavax.net.ssl.trustStorePassword=temporary-test-password","-Djavax.net.ssl.trustStoreType=PKCS12","-jar",jar.toString());
   builder.redirectErrorStream(true);builder.redirectOutput(dir.resolve("devflow-packaged.log").toFile());var env=builder.environment();
   env.put("SERVER_ADDRESS","127.0.0.1");env.put("SERVER_PORT",String.valueOf(port));env.put("SPRING_DATASOURCE_URL",mysql.getJdbcUrl());env.put("SPRING_DATASOURCE_USERNAME",mysql.getUsername());env.put("SPRING_DATASOURCE_PASSWORD",mysql.getPassword());env.put("SPRING_DATASOURCE_DRIVER_CLASS_NAME","com.mysql.cj.jdbc.Driver");
   env.put("DEVFLOW_LOCAL_AUTH_ENABLED","true");env.put("YUN_OIDC_MODE","off");env.put("DEVFLOW_AUTHORIZATION_MODE","database");env.put("DEVFLOW_PROJECT_API_ENABLED","true");env.put("DEVFLOW_WORK_ITEM_API_ENABLED","true");
   if("true".equals(System.getenv("MSGFLOW_TEST_REQUIREMENT_E2E"))){env.put("DEVFLOW_REQUIREMENT_API_ENABLED","true");env.put("DEVFLOW_MODULES_REQUIREMENT_ENABLED","true");}
   URI apiOrigin="true".equals(System.getenv("MSGFLOW_TEST_ACTUAL_LINK_FAILURE"))?URI.create("https://"+msgflow.getHost()+":18446"):msgflow;
   env.put("DEVFLOW_MSGFLOW_OPEN_API_ENABLED","true");env.put("DEVFLOW_MSGFLOW_OPEN_API_ORIGIN",apiOrigin.toString());env.put("DEVFLOW_MSGFLOW_OPEN_API_KEY",key);env.put("DEVFLOW_MSGFLOW_OPEN_API_NETWORKS",apiOrigin.getHost()+"/32");
   if("true".equals(System.getenv("MSGFLOW_TEST_RUNTIME_ORIGIN")))env.put("DEVFLOW_MSGFLOW_PUBLIC_ORIGIN",msgflow.toString());
   Process process=builder.start();
   try{
    var source=new DriverManagerDataSource(mysql.getJdbcUrl(),mysql.getUsername(),mysql.getPassword());var id=UUID.randomUUID();
    var origin=URI.create("http://127.0.0.1:"+port);var client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    long startDeadline=System.nanoTime()+Duration.ofSeconds(120).toNanos();boolean ready=false;
    while(process.isAlive()&&System.nanoTime()<startDeadline){try{client.send(HttpRequest.newBuilder(origin.resolve("/api/local-auth/login")).timeout(Duration.ofSeconds(2)).GET().build(),HttpResponse.BodyHandlers.discarding());ready=true;break;}catch(java.io.IOException ignored){Thread.sleep(250);}}
    assertTrue(ready,"packaged DevFlow did not start; see devflow-packaged.log");
    new LocalAccountBootstrap(source,new LocalAccountStore(source,new Pbkdf2PasswordHasher())).createFirst(id,"dev-user","temporary-password-123".toCharArray());
    new JdbcTenantBootstrap(source).createFirst(new TenantId("dev-tenant"),"测试团队",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true));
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
   } finally {process.destroy();if(!process.waitFor(15,java.util.concurrent.TimeUnit.SECONDS)){process.destroyForcibly();process.waitFor();}}
  }
 }
}
