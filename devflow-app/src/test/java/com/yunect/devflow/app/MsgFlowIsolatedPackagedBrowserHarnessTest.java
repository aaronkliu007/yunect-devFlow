package com.yunect.devflow.app;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.local.LocalAccountBootstrap;
import com.yunect.devflow.security.local.LocalAccountStore;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.junit.jupiter.api.Assertions.*;

/** Local-only browser fixture: the product JAR runs its real isolation-dev startup path. */
@EnabledIfSystemProperty(named="devflow.msgflow-isolated-packaged-browser",matches="true")
class MsgFlowIsolatedPackagedBrowserHarnessTest {
 private static final String PASSWORD="temporary_test_password";
 private static DataSource source(String url,String user){return new DriverManagerDataSource(url,user,PASSWORD);}
 private static Set<String> tables(DataSource source){return new HashSet<>(new JdbcTemplate(source).queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE()",String.class));}
 private static void grantTables(DataSource admin,String schema,String user,Set<String> tables) {
  var jdbc=new JdbcTemplate(admin);
  assertFalse(tables.isEmpty(),"migration produced no tables for "+schema);
  for(var table:tables){assertTrue(table.matches("[A-Za-z0-9_]+"));String privileges=table.startsWith("flyway_")?"SELECT":"SELECT,INSERT,UPDATE,DELETE";
   jdbc.execute("GRANT "+privileges+" ON `"+schema+"`.`"+table+"` TO '"+user+"'@'%'");}
 }
 @Test void serveUntilBrowserFinishes() throws Exception {
  Path dir=Path.of(System.getenv("MSGFLOW_CROSS_DIR"));var metadata=tools.jackson.databind.json.JsonMapper.shared().readTree(Files.readString(dir.resolve("ready.json")));
  URI msgflow=URI.create(metadata.get("origin").asString());String key=metadata.get("key").asString();
  try(var mysql=new MySQLContainer("mysql:8.4.13").withDatabaseName("browsercontrol").withUsername("browserbootstrap").withPassword(PASSWORD)){
   mysql.start();String rootUrl=mysql.getJdbcUrl();
   try(var c=DriverManager.getConnection(rootUrl,"root",PASSWORD);var s=c.createStatement()){
    for(var schema:List.of("browsertenant_a","browsertenant_b"))s.execute("CREATE DATABASE `"+schema+"`");
    for(var user:List.of("browser_control","a_project","a_work","b_project","b_work"))s.execute("CREATE USER '"+user+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");
   }
   var admin=source(rootUrl,"root");var tenantAAdmin=source(rootUrl.replace("/browsercontrol","/browsertenant_a"),"root");var tenantBAdmin=source(rootUrl.replace("/browsercontrol","/browsertenant_b"),"root");
   ControlSchemaMigration.run(Map.of("DEVFLOW_DATA_ISOLATION_MODE","tenant-module","SPRING_DATASOURCE_URL",rootUrl,"SPRING_DATASOURCE_USERNAME","root","SPRING_DATASOURCE_PASSWORD",PASSWORD));
   grantTables(admin,"browsercontrol","browser_control",tables(admin));
   for(var entry:Map.of("browsertenant_a",tenantAAdmin,"browsertenant_b",tenantBAdmin).entrySet()){
    String schema=entry.getKey(),suffix=schema.endsWith("_a")?"a":"b";var migration=entry.getValue();
    com.yunect.devflow.project.internal.ProjectSchemaMigrator.migrate(migration);var projectTables=tables(migration);
    com.yunect.devflow.workitem.internal.WorkItemSchemaMigrator.migrate(migration);var workTables=tables(migration);workTables.removeAll(projectTables);
    grantTables(admin,schema,suffix+"_project",projectTables);grantTables(admin,schema,suffix+"_work",workTables);
   }
   var control=source(rootUrl,"browser_control");var projects=source(rootUrl.replace("/browsercontrol","/browsertenant_a"),"a_project");var work=source(rootUrl.replace("/browsercontrol","/browsertenant_a"),"a_work");var otherProjects=source(rootUrl.replace("/browsercontrol","/browsertenant_b"),"b_project");var otherWork=source(rootUrl.replace("/browsercontrol","/browsertenant_b"),"b_work");
   try(var c=projects.getConnection();var s=c.createStatement()){assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM browsertenant_a.work_items"));assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM browsertenant_b.project_grants"));assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM browsercontrol.local_accounts"));assertThrows(java.sql.SQLException.class,()->s.execute("CREATE TABLE prohibited(id INT)"));}
   try(var c=work.getConnection();var s=c.createStatement()){assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM browsertenant_a.project_grants"));assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM browsertenant_b.work_items"));assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM browsercontrol.local_accounts"));}
   try(var c=otherProjects.getConnection();var s=c.createStatement()){assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM browsertenant_a.project_grants"));assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM browsertenant_b.work_items"));}
   try(var c=otherWork.getConnection();var s=c.createStatement()){assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM browsertenant_a.work_items"));assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM browsertenant_b.project_grants"));}
   try(var c=control.getConnection();var s=c.createStatement()){assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM browsertenant_a.project_grants"));assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM browsertenant_b.work_items"));}
   var account=UUID.randomUUID();var tenant=new TenantId("dev-tenant");var accounts=new LocalAccountStore(control,new Pbkdf2PasswordHasher());
   new LocalAccountBootstrap(control,accounts).createFirst(account,"dev-user","temporary-password-123".toCharArray());
   new JdbcTenantBootstrap(control).createFirst(tenant,"测试团队",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,account.toString(),true));
   var otherOwner=UUID.randomUUID();accounts.create(otherOwner,"dev-other","temporary-password-123".toCharArray());var otherTenant=new TenantId("dev-other-tenant");new JdbcTenantBootstrap(control).createAdditional(otherTenant,"另一团队",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,otherOwner.toString(),true));
   var reader=UUID.randomUUID();var outsider=UUID.randomUUID();accounts.create(reader,"dev-reader","temporary-password-123".toCharArray());accounts.create(outsider,"dev-no-access","temporary-password-123".toCharArray());
   var controlJdbc=new JdbcTemplate(control);for(var member:List.of(reader,outsider))controlJdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",tenant.value(),LocalSecurityConfiguration.LOCAL_ISSUER,member.toString(),"ACTIVE");
   Path configDir=Files.createTempDirectory(dir,"devflow-isolated-");Path config=configDir.resolve("application.properties");
   var props=new Properties();props.setProperty("devflow.data-isolation.mode","tenant-module");props.setProperty("devflow.data-isolation.max-connections","8");
   for(int i=0;i<4;i++){boolean first=i<2,project=i%2==0;String prefix="devflow.data-isolation.resources["+i+"].";props.setProperty(prefix+"tenant",first?tenant.value():otherTenant.value());props.setProperty(prefix+"module",project?"project":"work-item");props.setProperty(prefix+"url",rootUrl.replace("/browsercontrol",first?"/browsertenant_a":"/browsertenant_b"));props.setProperty(prefix+"username",(first?"a":"b")+(project?"_project":"_work"));props.setProperty(prefix+"password",PASSWORD);props.setProperty(prefix+"max-pool-size","2");}
   try(var out=Files.newOutputStream(config,StandardOpenOption.CREATE_NEW)){props.store(out,"local isolated cross-product test");}
   int port;try(var socket=new ServerSocket(0,0,InetAddress.getByName("127.0.0.1"))){port=socket.getLocalPort();}
   Path jar=Path.of(System.getenv("DEVFLOW_PACKAGED_JAR")).toAbsolutePath();assertTrue(Files.isRegularFile(jar));String java=Path.of(System.getProperty("java.home"),"bin","java.exe").toString();
   var builder=new ProcessBuilder(java,"-Djavax.net.ssl.trustStore="+System.getenv("MSGFLOW_CROSS_KEYSTORE"),"-Djavax.net.ssl.trustStorePassword=temporary-test-password","-Djavax.net.ssl.trustStoreType=PKCS12","-jar",jar.toString());
   builder.redirectErrorStream(true).redirectOutput(dir.resolve("devflow-packaged-isolated.log").toFile());var env=builder.environment();
   env.put("SPRING_CONFIG_LOCATION",configDir.toUri().toString());env.put("SPRING_PROFILES_ACTIVE","isolation-dev");env.put("SERVER_ADDRESS","127.0.0.1");env.put("SERVER_PORT",Integer.toString(port));
   env.put("SPRING_DATASOURCE_URL",rootUrl);env.put("SPRING_DATASOURCE_USERNAME","browser_control");env.put("SPRING_DATASOURCE_PASSWORD",PASSWORD);env.put("SPRING_DATASOURCE_DRIVER_CLASS_NAME","com.mysql.cj.jdbc.Driver");
   env.put("DEVFLOW_LOCAL_AUTH_ENABLED","true");env.put("YUN_OIDC_MODE","off");env.put("DEVFLOW_AUTHORIZATION_MODE","database");env.put("DEVFLOW_PROJECT_API_ENABLED","true");env.put("DEVFLOW_WORK_ITEM_API_ENABLED","true");
   env.put("DEVFLOW_MSGFLOW_OPEN_API_ENABLED","true");env.put("DEVFLOW_MSGFLOW_OPEN_API_ORIGIN",msgflow.toString());env.put("DEVFLOW_MSGFLOW_OPEN_API_KEY",key);env.put("DEVFLOW_MSGFLOW_OPEN_API_NETWORKS",msgflow.getHost()+"/32");env.put("DEVFLOW_MSGFLOW_PUBLIC_ORIGIN",msgflow.toString());
   Process process=null;try{process=builder.start();
    var origin=URI.create("http://127.0.0.1:"+port);var client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();long deadline=System.nanoTime()+Duration.ofSeconds(120).toNanos();boolean ready=false;
    while(process.isAlive()&&System.nanoTime()<deadline){try{client.send(HttpRequest.newBuilder(origin.resolve("/api/local-auth/login")).timeout(Duration.ofSeconds(2)).GET().build(),HttpResponse.BodyHandlers.discarding());ready=true;break;}catch(java.io.IOException ignored){Thread.sleep(250);}}
    assertTrue(ready,"isolated DevFlow JAR did not start; see devflow-packaged-isolated.log");
    var login=client.send(HttpRequest.newBuilder(origin.resolve("/api/local-auth/login")).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString("{\"username\":\"dev-user\",\"password\":\"temporary-password-123\"}")).build(),HttpResponse.BodyHandlers.ofString());assertEquals(200,login.statusCode());
    String token=tools.jackson.databind.json.JsonMapper.shared().readTree(login.body()).get("token").asString();
    var create=client.send(HttpRequest.newBuilder(origin.resolve("/api/v1/tenants/dev-tenant/projects")).header("Authorization","Bearer "+token).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString("{\"projectId\":\"project\",\"name\":\"协同测试项目\"}")).build(),HttpResponse.BodyHandlers.discarding());assertEquals(200,create.statusCode());
    var otherLogin=client.send(HttpRequest.newBuilder(origin.resolve("/api/local-auth/login")).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString("{\"username\":\"dev-other\",\"password\":\"temporary-password-123\"}")).build(),HttpResponse.BodyHandlers.ofString());assertEquals(200,otherLogin.statusCode());String otherToken=tools.jackson.databind.json.JsonMapper.shared().readTree(otherLogin.body()).get("token").asString();
    var createOther=client.send(HttpRequest.newBuilder(origin.resolve("/api/v1/tenants/dev-other-tenant/projects")).header("Authorization","Bearer "+otherToken).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString("{\"projectId\":\"project\",\"name\":\"另一团队项目\"}")).build(),HttpResponse.BodyHandlers.discarding());assertEquals(200,createOther.statusCode());
    var deniedA=client.send(HttpRequest.newBuilder(origin.resolve("/api/v1/tenants/dev-tenant/projects")).header("Authorization","Bearer "+otherToken).GET().build(),HttpResponse.BodyHandlers.ofString());assertEquals(403,deniedA.statusCode());assertFalse(deniedA.body().contains("协同测试项目"));
    var deniedB=client.send(HttpRequest.newBuilder(origin.resolve("/api/v1/tenants/dev-other-tenant/projects")).header("Authorization","Bearer "+token).GET().build(),HttpResponse.BodyHandlers.ofString());assertEquals(403,deniedB.statusCode());assertFalse(deniedB.body().contains("另一团队项目"));
    new JdbcTemplate(projects).update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"project",LocalSecurityConfiguration.LOCAL_ISSUER,reader.toString(),"VIEW");
    Files.writeString(dir.resolve("dev-ready.tmp"),tools.jackson.databind.json.JsonMapper.shared().writeValueAsString(Map.of("origin",origin.toString())),StandardOpenOption.CREATE_NEW);Files.move(dir.resolve("dev-ready.tmp"),dir.resolve("dev-ready.json"),StandardCopyOption.ATOMIC_MOVE);
    deadline=System.nanoTime()+Duration.ofMinutes(8).toNanos();while(!Files.exists(dir.resolve("dev-done"))&&System.nanoTime()<deadline)Thread.sleep(200);assertTrue(Files.exists(dir.resolve("dev-done")),"browser did not finish");
    assertEquals(1,new JdbcTemplate(projects).queryForObject("SELECT count(*) FROM project_catalog WHERE project_id='project'",Integer.class));
    assertEquals(1,new JdbcTemplate(work).queryForObject("SELECT count(*) FROM work_items WHERE title='真实链路工作项'",Integer.class));
    assertEquals(0,new JdbcTemplate(otherWork).queryForObject("SELECT count(*) FROM work_items WHERE title='真实链路工作项'",Integer.class));
    String itemId=new JdbcTemplate(work).queryForObject("SELECT id FROM work_items WHERE title='真实链路工作项'",String.class);
    var deniedItem=client.send(HttpRequest.newBuilder(origin.resolve("/api/v1/tenants/dev-tenant/projects/project/work-items/"+itemId)).header("Authorization","Bearer "+otherToken).GET().build(),HttpResponse.BodyHandlers.ofString());assertEquals(403,deniedItem.statusCode());assertFalse(deniedItem.body().contains("真实链路工作项"));
   }finally{if(process!=null){process.destroy();if(!process.waitFor(15,TimeUnit.SECONDS)){process.destroyForcibly();process.waitFor();}}Files.deleteIfExists(config);Files.deleteIfExists(configDir);}
  }
 }
}
